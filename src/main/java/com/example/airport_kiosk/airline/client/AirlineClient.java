package com.example.airport_kiosk.airline.client;

import com.example.airport_kiosk.common.exception.BusinessException;
import com.example.airport_kiosk.common.exception.ErrorCode;
import com.example.airport_kiosk.interfacelog.service.InterfaceLogService;
import java.net.SocketTimeoutException;
import java.nio.charset.StandardCharsets;
import lombok.RequiredArgsConstructor;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.core.NestedExceptionUtils;
import org.springframework.http.HttpStatus;
import org.springframework.http.InvalidMediaTypeException;
import org.springframework.http.MediaType;
import org.springframework.stereotype.Component;
import org.springframework.util.StringUtils;
import org.springframework.web.client.HttpClientErrorException;
import org.springframework.web.client.ResourceAccessException;
import org.springframework.web.client.RestClient;
import org.springframework.web.client.RestClientException;
import org.springframework.web.client.RestClientResponseException;

/** 키오스크가 항공사 시스템을 HTTP로 호출하는 클라이언트. 호출할 때마다 연계 로그를 남긴다 */
@Component
@RequiredArgsConstructor
public class AirlineClient {

    private static final Logger log = LoggerFactory.getLogger(AirlineClient.class);
    private static final String INTERFACE_NAME = "AIRLINE_RESERVATION";

    private final RestClient airlineRestClient;
    private final InterfaceLogService interfaceLogService;

    public AirlineReservation findReservation(String pnr, String lastName) {
        long startedAt = System.nanoTime();
        String resultCode = "ERROR";
        boolean success = false;
        try {
            // 성이 주소와 접속 기록에 남지 않도록 POST 본문으로 보낸다
            AirlineReservation reservation = airlineRestClient.post()
                    .uri("/reservations/search")
                    .contentType(MediaType.APPLICATION_JSON)
                    .body(new AirlineReservationRequest(pnr, lastName))
                    .retrieve()
                    .body(AirlineReservation.class);
            if (reservation == null) {
                log.warn("항공사 응답의 본문이 비어 있음: interfaceName={}", INTERFACE_NAME);
                throw new BusinessException(ErrorCode.AIRLINE_ERROR);
            }
            // 서버가 판단이나 저장에 쓰는 값이 없으면 업무를 진행할 수 없다. 응답 해석 실패와 같게 기록한다
            // 로그 저장(finally) 전에 검사해야 연계 로그가 실제 결과(ERROR/N)와 일치한다
            String missingField = findMissingField(reservation);
            if (missingField != null) {
                log.warn("항공사 응답 오류: interfaceName={}, resultCode={}, cause=필수값 누락({})",
                        INTERFACE_NAME, resultCode, missingField);
                throw new BusinessException(ErrorCode.AIRLINE_ERROR);
            }
            // 요청한 예약이 아닌 응답이면 다른 승객의 이름을 보여 주거나 체크인·수하물에 저장하게 된다
            // 두 예약번호는 로그에 남기지 않고 이유만 남긴다 (요청 예약번호는 연계 로그의 요청 요약에 이미 있다)
            if (!reservation.getPnr().equals(pnr)) {
                log.warn("항공사 응답 오류: interfaceName={}, resultCode={}, cause=pnr 불일치",
                        INTERFACE_NAME, resultCode);
                throw new BusinessException(ErrorCode.AIRLINE_ERROR);
            }
            // 컬럼보다 긴 값은 저장할 때 DB 오류(500)가 되고, 음수 허용량은 모든 수하물을 초과로 판정하게 된다
            // 저장 전에 연계 오류로 멈추고, 필드 이름과 이유만 남긴다
            String outOfRange = findOutOfRangeField(reservation);
            if (outOfRange != null) {
                log.warn("항공사 응답 오류: interfaceName={}, resultCode={}, cause={}",
                        INTERFACE_NAME, resultCode, outOfRange);
                throw new BusinessException(ErrorCode.AIRLINE_ERROR);
            }
            resultCode = String.valueOf(HttpStatus.OK.value());
            success = true;
            return reservation;
        } catch (HttpClientErrorException.NotFound e) {
            resultCode = String.valueOf(HttpStatus.NOT_FOUND.value());
            // 항공사가 '예약 없음'이라고 답한 404만 예약 없음으로 본다. 통신은 정상이므로 연계는 성공으로 기록한다
            if (isReservationNotFound(e)) {
                success = true;
                throw new BusinessException(ErrorCode.RESERVATION_NOT_FOUND);
            }
            // 주소를 잘못 설정한 404 등은 연계 장애다. 예약이 없다고 안내하면 승객이 잘못 입력한 줄 알게 된다
            // 응답 본문은 남기지 않고 이유만 남긴다
            log.warn("항공사 응답 오류: interfaceName={}, resultCode={}, cause=예약 없음 응답이 아님",
                    INTERFACE_NAME, resultCode);
            throw new BusinessException(ErrorCode.AIRLINE_ERROR);
        } catch (RestClientResponseException e) {
            resultCode = String.valueOf(e.getStatusCode().value());
            logFailure(resultCode, e);
            throw new BusinessException(ErrorCode.AIRLINE_ERROR);
        } catch (RestClientException e) {
            boolean timeout = isTimeout(e);
            if (timeout) {
                resultCode = "TIMEOUT";
            }
            logFailure(resultCode, e);
            ErrorCode errorCode = timeout ? ErrorCode.AIRLINE_TIMEOUT : ErrorCode.AIRLINE_ERROR;
            // 응답을 받은 뒤의 오류는 응답 본문이 들어 있을 수 있어 원인 예외를 담지 않는다
            if (e instanceof ResourceAccessException) {
                throw new BusinessException(errorCode, e);
            }
            throw new BusinessException(errorCode);
        } catch (InvalidMediaTypeException e) {
            // 응답의 Content-Type 형식이 잘못된 경우. RestClientException이 아니어서 따로 잡는다
            // 예외 메시지에 헤더 값이 들어 있어 예외 종류만 남기고 원인 예외도 담지 않는다
            log.warn("항공사 응답 오류: interfaceName={}, resultCode={}, cause={}",
                    INTERFACE_NAME, resultCode, e.getClass().getSimpleName());
            throw new BusinessException(ErrorCode.AIRLINE_ERROR);
        } finally {
            long elapsedMs = (System.nanoTime() - startedAt) / 1_000_000;
            saveLog(pnr, resultCode, success, elapsedMs);
        }
    }

    // 빠진 값의 이름을 돌려준다 (없으면 null). 값 자체는 개인정보일 수 있어 로그에 남기지 않는다
    // 문자열은 빈 값도 빠진 것으로 본다. Oracle은 빈 문자열을 NULL로 저장해 NOT NULL 컬럼에 넣을 수 없다
    private String findMissingField(AirlineReservation reservation) {
        // 체크인 가능 시간 판단, 탑승 시각 계산
        if (reservation.getDepTime() == null) {
            return "depTime";
        }
        // 좌석 조회·배정, CHECKIN 저장
        if (reservation.getFlightId() == null) {
            return "flightId";
        }
        // 체크인 때 SEAT·CHECKIN·BOARDING_PASS에 저장
        if (!StringUtils.hasText(reservation.getPnr())) {
            return "pnr";
        }
        if (!StringUtils.hasText(reservation.getLastName())) {
            return "lastName";
        }
        if (!StringUtils.hasText(reservation.getFirstName())) {
            return "firstName";
        }
        if (!StringUtils.hasText(reservation.getGate())) {
            return "gate";
        }
        return null;
    }

    // 범위를 넘은 필드와 이유를 돌려준다 (없으면 null). 크기는 schema.sql의 저장 컬럼과 맞춘다
    // Oracle은 VARCHAR2 길이를 바이트로 센다(NLS_LENGTH_SEMANTICS=BYTE, AL32UTF8). 한글은 한 글자가 3바이트다
    private String findOutOfRangeField(AirlineReservation reservation) {
        // CHECKIN.last_name·first_name VARCHAR2(50)
        if (exceedsBytes(reservation.getLastName(), 50)) {
            return "lastName 길이 초과";
        }
        if (exceedsBytes(reservation.getFirstName(), 50)) {
            return "firstName 길이 초과";
        }
        // BOARDING_PASS.gate VARCHAR2(5)
        if (exceedsBytes(reservation.getGate(), 5)) {
            return "gate 길이 초과";
        }
        // 무게 판정 기준. 0은 위탁 수하물이 없는 운임으로 본다
        if (reservation.getBaggageAllowanceKg() < 0) {
            return "baggageAllowanceKg 음수";
        }
        return null;
    }

    private boolean exceedsBytes(String value, int maxBytes) {
        return value.getBytes(StandardCharsets.UTF_8).length > maxBytes;
    }

    // 404 본문이 오류 형식 { code, message }이고 code가 RESERVATION_NOT_FOUND인지 본다.
    // 본문이 없거나 JSON이 아니면(주소 없음 등) 해석 예외가 나므로 '예약 없음'이 아닌 것으로 본다
    private boolean isReservationNotFound(HttpClientErrorException.NotFound e) {
        try {
            AirlineErrorResponse body = e.getResponseBodyAs(AirlineErrorResponse.class);
            return body != null && ErrorCode.RESERVATION_NOT_FOUND.name().equals(body.code());
        } catch (RuntimeException notErrorFormat) {
            return false;
        }
    }

    private boolean isTimeout(Throwable e) {
        for (Throwable cause = e; cause != null; cause = cause.getCause()) {
            if (cause instanceof SocketTimeoutException) {
                return true;
            }
        }
        return false;
    }

    // 통신 실패는 원인 예외까지 남긴다. 응답을 받은 뒤의 오류는 본문에 개인정보가 있을 수 있어 예외 종류만 남긴다
    private void logFailure(String resultCode, RestClientException e) {
        if (e instanceof ResourceAccessException) {
            log.warn("항공사 통신 실패: interfaceName={}, resultCode={}", INTERFACE_NAME, resultCode, e);
            return;
        }
        String cause = NestedExceptionUtils.getMostSpecificCause(e).getClass().getSimpleName();
        log.warn("항공사 응답 오류: interfaceName={}, resultCode={}, cause={}", INTERFACE_NAME, resultCode, cause);
    }

    // 로그 저장에 실패해도 승객의 업무는 계속한다. 이름은 개인정보이므로 남기지 않는다
    private void saveLog(String pnr, String resultCode, boolean success, long elapsedMs) {
        try {
            interfaceLogService.save(INTERFACE_NAME, "pnr=" + pnr, resultCode, success, elapsedMs);
        } catch (RuntimeException e) {
            log.error("연계 로그 저장 실패: interfaceName={}, resultCode={}", INTERFACE_NAME, resultCode, e);
        }
    }
}
