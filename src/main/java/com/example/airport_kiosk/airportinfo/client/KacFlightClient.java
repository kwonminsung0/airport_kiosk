package com.example.airport_kiosk.airportinfo.client;

import com.example.airport_kiosk.airportinfo.client.KacFlightStatusInterpreter.Interpretation;
import com.example.airport_kiosk.airportinfo.dto.FlightStatusResponse;
import com.example.airport_kiosk.interfacelog.service.InterfaceLogService;
import java.io.IOException;
import java.net.SocketTimeoutException;
import java.nio.charset.StandardCharsets;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.core.NestedExceptionUtils;
import org.springframework.http.InvalidMediaTypeException;
import org.springframework.stereotype.Component;
import org.springframework.util.StringUtils;
import org.springframework.web.client.RestClient;
import org.springframework.web.client.RestClient.RequestHeadersSpec.ConvertibleClientHttpResponse;
import org.springframework.web.client.RestClientException;
import org.springframework.web.util.UriUtils;

/**
 * 키오스크가 공항공사 운항정보 API를 HTTP로 호출해 운항 상태를 받는 클라이언트. 호출할 때마다 연계 로그를 남긴다.
 * 운항 상태는 부가 정보라서, 연계에 실패해도 예외를 던지지 않고 UNKNOWN을 돌려준다 (체크인은 계속한다, F-4)
 */
@Component
public class KacFlightClient {

    private static final Logger log = LoggerFactory.getLogger(KacFlightClient.class);
    private static final String INTERFACE_NAME = "KAC_FLIGHT_STATUS";
    private static final String ERROR_RESULT_CODE = "ERROR";
    private static final String TIMEOUT_RESULT_CODE = "TIMEOUT";
    // INTERFACE_LOG의 컬럼 크기 (Oracle은 VARCHAR2 길이를 바이트로 센다)
    private static final int RESULT_CODE_MAX_BYTES = 50;
    private static final int REQUEST_SUMMARY_MAX_BYTES = 500;

    private final RestClient kacRestClient;
    private final InterfaceLogService interfaceLogService;
    private final String serviceKey;
    private final String airportCode;

    public KacFlightClient(RestClient kacRestClient, InterfaceLogService interfaceLogService,
                           @Value("${kac.service-key}") String serviceKey,
                           @Value("${kac.airport-code}") String airportCode) {
        this.kacRestClient = kacRestClient;
        this.interfaceLogService = interfaceLogService;
        this.serviceKey = serviceKey;
        this.airportCode = airportCode;
    }

    /** 응답의 HTTP 상태와 본문. 본문을 읽지 못한 오류 응답이면 body는 null이다 */
    private record HttpResult(int status, boolean successful, KacFlightResponse body) {
    }

    /**
     * @param opsFlightNo 운항 편명 (FLIGHT.ops_flight_no). 없으면 호출하지 않는다
     */
    public FlightStatusResponse findFlightStatus(String opsFlightNo) {
        // 호출하지 않았으므로 연계 로그도 남기지 않는다
        if (!StringUtils.hasText(opsFlightNo)) {
            return FlightStatusResponse.unknown();
        }
        long startedAt = System.nanoTime();
        String resultCode = ERROR_RESULT_CODE;
        boolean success = false;
        String detail = null;
        try {
            // 1. 요청 주소 만들기. 인증키는 이미 인코딩된 값이라 그대로 붙이고(EncodingMode.NONE), 편명만 직접 인코딩한다
            RestClient.RequestHeadersSpec<?> request;
            try {
                request = kacRestClient.get()
                        .uri(builder -> builder.path("/info")
                                .queryParam("serviceKey", serviceKey)
                                .queryParam("schFln", UriUtils.encodeQueryParam(opsFlightNo, StandardCharsets.UTF_8))
                                .queryParam("schAirCode", airportCode)
                                .queryParam("schIOType", "O")
                                .queryParam("type", "json")
                                .build());
            } catch (IllegalArgumentException e) {
                // 키 형식이 잘못되면 여기서 실패한다. 예외 메시지에 키가 든 주소가 있어 예외 종류만 남긴다
                log.warn("공항공사 요청 주소 생성 실패: interfaceName={}, cause={}",
                        INTERFACE_NAME, e.getClass().getSimpleName());
                return FlightStatusResponse.unknown();
            }

            // 2. 호출. 게이트웨이 오류가 어떤 HTTP 상태로 오든 본문의 returnReasonCode를 남기려고 exchange로 직접 읽는다
            HttpResult http = request.exchange((clientRequest, response) -> readResponse(response));

            // 3. 해석
            Interpretation result = interpretHttpResult(http, opsFlightNo);
            resultCode = fitResultCode(result.resultCode());
            success = result.success();
            detail = result.detail();
            if (detail != null) {
                log.warn("공항공사 응답 확인 필요: interfaceName={}, resultCode={}, detail={}",
                        INTERFACE_NAME, resultCode, detail);
            }
            return new FlightStatusResponse(result.status(), result.changedTime());
        } catch (RestClientException | InvalidMediaTypeException e) {
            // 통신 실패·타임아웃·응답 읽기 실패. RestClient의 예외 메시지에는 키가 든 요청 주소가 있어
            // 메시지와 스택은 남기지 않고 예외 종류 이름만 남긴다
            if (isTimeout(e)) {
                resultCode = TIMEOUT_RESULT_CODE;
            }
            log.warn("공항공사 통신 실패: interfaceName={}, resultCode={}, cause={}", INTERFACE_NAME, resultCode,
                    NestedExceptionUtils.getMostSpecificCause(e).getClass().getSimpleName());
            return FlightStatusResponse.unknown();
        } catch (RuntimeException e) {
            // 우리 코드의 버그(NPE 등). 체크인은 막지 않되, 조용히 UNKNOWN으로 묻히지 않도록 ERROR와 스택을 남긴다
            log.error("공항공사 연계 처리 중 예상하지 못한 오류: interfaceName={}", INTERFACE_NAME, e);
            return FlightStatusResponse.unknown();
        } finally {
            long elapsedMs = (System.nanoTime() - startedAt) / 1_000_000;
            saveLog(opsFlightNo, success ? null : detail, resultCode, success, elapsedMs);
        }
    }

    // 해석은 응답 샘플로 따로 테스트한다 (KacFlightStatusInterpreter). 테스트에서 버그 상황을 만들 수 있게 메서드로 둔다
    Interpretation interpret(KacFlightResponse response, String opsFlightNo) {
        return KacFlightStatusInterpreter.interpret(response, opsFlightNo, airportCode);
    }

    private HttpResult readResponse(ConvertibleClientHttpResponse response) throws IOException {
        int status = response.getStatusCode().value();
        if (response.getStatusCode().is2xxSuccessful()) {
            return new HttpResult(status, true, response.bodyTo(KacFlightResponse.class));
        }
        // 오류 상태: 게이트웨이 오류 본문이면 읽고, JSON이 아니면(HTML 오류 페이지 등) 상태 코드만 남긴다
        try {
            return new HttpResult(status, false, response.bodyTo(KacFlightResponse.class));
        } catch (RestClientException notJson) {
            return new HttpResult(status, false, null);
        }
    }

    private Interpretation interpretHttpResult(HttpResult http, String opsFlightNo) {
        if (http.successful()) {
            if (http.body() == null) {
                return Interpretation.failure(ERROR_RESULT_CODE, "응답 본문 없음");
            }
            return interpret(http.body(), opsFlightNo);
        }
        // 오류 상태여도 게이트웨이 오류 본문이면 그 결과 코드(returnReasonCode)를 남긴다
        if (http.body() != null && http.body().gatewayError() != null) {
            return interpret(http.body(), opsFlightNo);
        }
        return Interpretation.failure(String.valueOf(http.status()), "HTTP 오류 응답");
    }

    private boolean isTimeout(Throwable e) {
        for (Throwable cause = e; cause != null; cause = cause.getCause()) {
            if (cause instanceof SocketTimeoutException) {
                return true;
            }
        }
        return false;
    }

    // 외부에서 온 결과 코드가 비었거나(Oracle은 빈 문자열을 NULL로 본다) 컬럼보다 길면 저장할 때 DB 오류가 나므로 ERROR로 바꾼다
    private String fitResultCode(String resultCode) {
        if (!StringUtils.hasText(resultCode) || exceedsBytes(resultCode, RESULT_CODE_MAX_BYTES)) {
            return ERROR_RESULT_CODE;
        }
        return resultCode;
    }

    // 요청 요약에는 운항 편명만 남기고 인증키는 남기지 않는다. 실패면 이유(errMsg 등)를 붙이되, 컬럼보다 길면 뺀다
    private void saveLog(String opsFlightNo, String failureDetail, String resultCode, boolean success,
                         long elapsedMs) {
        String summary = "opsFlightNo=" + opsFlightNo;
        if (failureDetail != null) {
            String withDetail = summary + ", " + failureDetail;
            if (!exceedsBytes(withDetail, REQUEST_SUMMARY_MAX_BYTES)) {
                summary = withDetail;
            }
        }
        try {
            interfaceLogService.save(INTERFACE_NAME, summary, resultCode, success, elapsedMs);
        } catch (RuntimeException e) {
            log.error("연계 로그 저장 실패: interfaceName={}, resultCode={}", INTERFACE_NAME, resultCode, e);
        }
    }

    private boolean exceedsBytes(String value, int maxBytes) {
        return value.getBytes(StandardCharsets.UTF_8).length > maxBytes;
    }
}
