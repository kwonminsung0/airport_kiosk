package com.example.airport_kiosk.airportinfo.client;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.anyBoolean;
import static org.mockito.ArgumentMatchers.anyLong;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.doThrow;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.springframework.test.web.client.match.MockRestRequestMatchers.method;
import static org.springframework.test.web.client.match.MockRestRequestMatchers.requestTo;
import static org.springframework.test.web.client.response.MockRestResponseCreators.withException;
import static org.springframework.test.web.client.response.MockRestResponseCreators.withServerError;
import static org.springframework.test.web.client.response.MockRestResponseCreators.withStatus;
import static org.springframework.test.web.client.response.MockRestResponseCreators.withSuccess;

import ch.qos.logback.classic.Level;
import ch.qos.logback.classic.Logger;
import ch.qos.logback.classic.spi.ILoggingEvent;
import ch.qos.logback.classic.spi.ThrowableProxyUtil;
import ch.qos.logback.core.read.ListAppender;
import com.example.airport_kiosk.airportinfo.client.KacFlightStatusInterpreter.Interpretation;
import com.example.airport_kiosk.airportinfo.dto.FlightStatus;
import com.example.airport_kiosk.airportinfo.dto.FlightStatusResponse;
import com.example.airport_kiosk.common.config.RestClientConfig;
import com.example.airport_kiosk.interfacelog.service.InterfaceLogService;
import java.io.IOException;
import java.io.InputStream;
import java.net.ConnectException;
import java.net.SocketTimeoutException;
import java.nio.charset.StandardCharsets;
import java.time.LocalTime;
import java.util.stream.Stream;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.Arguments;
import org.junit.jupiter.params.provider.MethodSource;
import org.mockito.ArgumentCaptor;
import org.slf4j.LoggerFactory;
import org.springframework.dao.DataAccessResourceFailureException;
import org.springframework.http.HttpHeaders;
import org.springframework.http.HttpMethod;
import org.springframework.http.HttpStatus;
import org.springframework.http.MediaType;
import org.springframework.test.web.client.MockRestServiceServer;
import org.springframework.test.web.client.ResponseCreator;
import org.springframework.web.client.RestClient;

class KacFlightClientTest {

    private static final String BASE_URL = "http://kac.test";
    // 포털이 주는 일반 인증키처럼 이미 인코딩된 값 (%2B, %2F, %3D 포함). 실제 키가 아니다
    private static final String SERVICE_KEY = "TestKey%2Babc%2Fdef%3D%3D";
    private static final String INTERFACE_NAME = "KAC_FLIGHT_STATUS";
    // 키가 한 번만 인코딩된 상태로 나가야 한다 (%가 %25로 바뀌면 SERVICE_KEY_IS_NOT_REGISTERED_ERROR)
    private static final String URL = BASE_URL + "/info?serviceKey=" + SERVICE_KEY
            + "&schFln=KE1013&schAirCode=GMP&schIOType=O&type=json";

    private final InterfaceLogService interfaceLogService = mock(InterfaceLogService.class);
    private final Logger logger = (Logger) LoggerFactory.getLogger(KacFlightClient.class);
    private final ListAppender<ILoggingEvent> logs = new ListAppender<>();
    private RestClient.Builder builder;
    private MockRestServiceServer server;
    private KacFlightClient kacFlightClient;

    @BeforeEach
    void setUp() {
        // 운영 코드와 같은 주소 설정(EncodingMode.NONE)을 써야 실제로 나가는 주소를 검증할 수 있다
        builder = RestClient.builder().uriBuilderFactory(RestClientConfig.kacUriBuilderFactory(BASE_URL));
        server = MockRestServiceServer.bindTo(builder).build();
        kacFlightClient = new KacFlightClient(builder.build(), interfaceLogService, SERVICE_KEY, "GMP");
        logs.start();
        logger.addAppender(logs);
    }

    @AfterEach
    void removeAppender() {
        logger.detachAppender(logs);
    }

    // ===== 정상 응답 =====

    @Test
    @DisplayName("인증키는 포털 키 그대로(한 번만 인코딩된 상태) 나가고 %25가 없다")
    void sendsServiceKeyWithoutDoubleEncoding() throws IOException {
        server.expect(requestTo(URL)).andExpect(method(HttpMethod.GET))
                .andRespond(withSuccess(sample("kac/kac-sample-single.json"), MediaType.APPLICATION_JSON));

        kacFlightClient.findFlightStatus("KE1013");

        server.verify();
        assertThat(URL).doesNotContain("%25");
    }

    @Test
    @DisplayName("인증키 외의 값(편명)은 클라이언트가 직접 인코딩한다")
    void encodesFlightNo() throws IOException {
        server.expect(requestTo(URL.replace("schFln=KE1013", "schFln=KE%201013%26x")))
                .andRespond(withSuccess(sample("kac/kac-sample-single.json"), MediaType.APPLICATION_JSON));

        kacFlightClient.findFlightStatus("KE 1013&x");

        server.verify();
    }

    @Test
    @DisplayName("실제 단건 응답(출발)이면 정상이고, 결과 코드 00·성공으로 기록한다")
    void normal() throws IOException {
        respond(withSuccess(sample("kac/kac-sample-single.json"), MediaType.APPLICATION_JSON));

        FlightStatusResponse result = kacFlightClient.findFlightStatus("KE1013");

        assertThat(result.getStatus()).isEqualTo(FlightStatus.NORMAL);
        assertThat(result.getChangedTime()).isNull();
        verifyLog("opsFlightNo=KE1013", "00", true);
    }

    @Test
    @DisplayName("지연이면 변경 시각과 함께 돌려준다")
    void delayed() {
        respond(withSuccess(itemJson("지연", "\"0710\""), MediaType.APPLICATION_JSON));

        FlightStatusResponse result = kacFlightClient.findFlightStatus("KE1013");

        assertThat(result.getStatus()).isEqualTo(FlightStatus.DELAYED);
        assertThat(result.getChangedTime()).isEqualTo(LocalTime.of(7, 10));
        verifyLog("opsFlightNo=KE1013", "00", true);
    }

    @Test
    @DisplayName("(가정한 값) 결항이면 결항을 돌려준다")
    void cancelled() {
        respond(withSuccess(itemJson("결항", "null"), MediaType.APPLICATION_JSON));

        assertThat(kacFlightClient.findFlightStatus("KE1013").getStatus()).isEqualTo(FlightStatus.CANCELLED);
        verifyLog("opsFlightNo=KE1013", "00", true);
    }

    @Test
    @DisplayName("모르는 상태 값이면 확인 불가지만 통신은 정상이므로 00·성공으로 기록하고, 그 값을 경고 로그로 남긴다")
    void unknownRemark() {
        respond(withSuccess(itemJson("탑승준비", "null"), MediaType.APPLICATION_JSON));

        assertThat(kacFlightClient.findFlightStatus("KE1013").getStatus()).isEqualTo(FlightStatus.UNKNOWN);
        verifyLog("opsFlightNo=KE1013", "00", true);
        assertThat(logs.list).anySatisfy(event -> {
            assertThat(event.getLevel()).isEqualTo(Level.WARN);
            assertThat(event.getFormattedMessage()).contains("모르는 운항 상태: 탑승준비");
        });
    }

    // ===== 연계 실패: 모두 UNKNOWN이고 실패로 기록한다 (F-4) =====

    @Test
    @DisplayName("요청한 편명의 결과가 없으면 확인 불가이고, 결과 없음을 요약에 남겨 실패로 기록한다")
    void noResult() throws IOException {
        server.expect(requestTo(URL.replace("schFln=KE1013", "schFln=KE9999")))
                .andRespond(withSuccess(sample("kac/kac-sample-single.json"), MediaType.APPLICATION_JSON));

        assertThat(kacFlightClient.findFlightStatus("KE9999").getStatus()).isEqualTo(FlightStatus.UNKNOWN);
        verifyLog("opsFlightNo=KE9999, 요청한 편명의 결과 없음", "00", false);
    }

    @ParameterizedTest(name = "{0}")
    @DisplayName("통신 실패·서버 오류·응답 형식 이상이면 확인 불가이고, 실패로 기록한다")
    @MethodSource("failures")
    void unknownOnFailure(String name, ResponseCreator response, String resultCode) {
        respond(response);

        FlightStatusResponse result = kacFlightClient.findFlightStatus("KE1013");

        assertThat(result.getStatus()).isEqualTo(FlightStatus.UNKNOWN);
        assertThat(result.getChangedTime()).isNull();
        verify(interfaceLogService)
                .save(eq(INTERFACE_NAME), anyString(), eq(resultCode), eq(false), anyLong());
    }

    @ParameterizedTest(name = "{0}")
    @DisplayName("연계에 실패해도 애플리케이션 로그와 연계 로그에 인증키가 남지 않는다")
    @MethodSource("failures")
    void doesNotLogServiceKeyOnFailure(String name, ResponseCreator response, String resultCode) {
        respond(response);

        kacFlightClient.findFlightStatus("KE1013");

        assertThat(logs.list).isNotEmpty();
        assertNoServiceKeyInLogs();
        ArgumentCaptor<String> summary = ArgumentCaptor.forClass(String.class);
        ArgumentCaptor<String> code = ArgumentCaptor.forClass(String.class);
        verify(interfaceLogService).save(eq(INTERFACE_NAME), summary.capture(), code.capture(), eq(false), anyLong());
        assertThat(summary.getValue()).doesNotContain(SERVICE_KEY);
        assertThat(code.getValue()).doesNotContain(SERVICE_KEY);
    }

    static Stream<Arguments> failures() {
        return Stream.of(
                Arguments.of("읽기 타임아웃", withException(new SocketTimeoutException("Read timed out")), "TIMEOUT"),
                Arguments.of("연결 실패", withException(new ConnectException("Connection refused")), "ERROR"),
                Arguments.of("500 HTML", withServerError().contentType(MediaType.TEXT_HTML).body("<html>error</html>"),
                        "500"),
                Arguments.of("JSON이 아님", withSuccess("<html>not json</html>", MediaType.TEXT_HTML), "ERROR"),
                Arguments.of("깨진 JSON", withSuccess("{\"response\":", MediaType.APPLICATION_JSON), "ERROR"),
                Arguments.of("본문 없음", withSuccess(), "ERROR"),
                Arguments.of("Content-Type 형식 이상",
                        withSuccess().header(HttpHeaders.CONTENT_TYPE, "not-a-type").body("{}"), "ERROR"));
    }

    @Test
    @DisplayName("통신 실패의 애플리케이션 로그에는 예외 종류 이름만 남고 스택 트레이스는 남지 않는다")
    void logsOnlyExceptionTypeOnCommunicationFailure() {
        respond(withException(new SocketTimeoutException("Read timed out")));

        kacFlightClient.findFlightStatus("KE1013");

        assertThat(logs.list).singleElement().satisfies(event -> {
            assertThat(event.getLevel()).isEqualTo(Level.WARN);
            assertThat(event.getFormattedMessage()).contains("SocketTimeoutException");
            assertThat(event.getThrowableProxy()).isNull();
        });
    }

    @ParameterizedTest(name = "HTTP {0}")
    @DisplayName("게이트웨이 오류 응답은 HTTP 상태와 관계없이 returnReasonCode(30)를 결과 코드로, errMsg를 요약에 남긴다")
    @MethodSource("gatewayErrorStatuses")
    void gatewayError(HttpStatus status) throws IOException {
        respond(withStatus(status).contentType(MediaType.APPLICATION_JSON)
                .body(sample("kac/kac-sample-error-key.json")));

        assertThat(kacFlightClient.findFlightStatus("KE1013").getStatus()).isEqualTo(FlightStatus.UNKNOWN);
        verifyLog("opsFlightNo=KE1013, errMsg=SERVICE_KEY_IS_NOT_REGISTERED_ERROR", "30", false);
    }

    static Stream<HttpStatus> gatewayErrorStatuses() {
        return Stream.of(HttpStatus.OK, HttpStatus.UNAUTHORIZED);
    }

    @Test
    @DisplayName("외부 결과 코드가 result_code 컬럼(50바이트)보다 길면 ERROR로, 요약이 500바이트를 넘으면 편명만 남긴다")
    void truncatesLongExternalValues() {
        String longCode = "9".repeat(51);
        String longErrMsg = "E".repeat(500);
        respond(withSuccess("""
                {"OpenAPI_ServiceResponse":{"cmmMsgHeader":{"errMsg":"%s","returnAuthMsg":"x","returnReasonCode":"%s"}}}
                """.formatted(longErrMsg, longCode), MediaType.APPLICATION_JSON));

        assertThat(kacFlightClient.findFlightStatus("KE1013").getStatus()).isEqualTo(FlightStatus.UNKNOWN);
        verifyLog("opsFlightNo=KE1013", "ERROR", false);
    }

    @ParameterizedTest(name = "{0}: [{1}]")
    @DisplayName("외부 결과 코드가 빈 문자열이거나 공백뿐이면 ERROR로 바꿔 연계 로그에 남긴다 (Oracle은 빈 문자열을 NULL로 봐서 저장하지 못한다)")
    @MethodSource("blankResultCodes")
    void replacesBlankResultCode(String field, String code, String json, String summary) {
        respond(withSuccess(json.formatted(code), MediaType.APPLICATION_JSON));

        assertThat(kacFlightClient.findFlightStatus("KE1013").getStatus()).isEqualTo(FlightStatus.UNKNOWN);
        verifyLog(summary, "ERROR", false);
    }

    static Stream<Arguments> blankResultCodes() {
        String gatewayError = """
                {"OpenAPI_ServiceResponse":{"cmmMsgHeader":{"errMsg":"SOME_ERROR","returnAuthMsg":"x","returnReasonCode":"%s"}}}
                """;
        String header = """
                {"response":{"header":{"resultCode":"%s","resultMsg":"x"}}}
                """;
        String gatewaySummary = "opsFlightNo=KE1013, errMsg=SOME_ERROR";
        String headerSummary = "opsFlightNo=KE1013, resultCode가 00이 아님";
        return Stream.of(
                Arguments.of("returnReasonCode", "", gatewayError, gatewaySummary),
                Arguments.of("returnReasonCode", "  ", gatewayError, gatewaySummary),
                Arguments.of("resultCode", "", header, headerSummary),
                Arguments.of("resultCode", "  ", header, headerSummary));
    }

    // ===== 호출하지 않는 경우 =====

    @ParameterizedTest(name = "[{0}]")
    @DisplayName("운항 편명이 없으면 호출하지 않고 확인 불가이며, 호출하지 않았으므로 연계 로그도 남기지 않는다")
    @MethodSource("blankFlightNos")
    void unknownWithoutCallWhenNoOpsFlightNo(String opsFlightNo) {
        FlightStatusResponse result = kacFlightClient.findFlightStatus(opsFlightNo);

        assertThat(result.getStatus()).isEqualTo(FlightStatus.UNKNOWN);
        server.verify();
        verifyNoInteractions(interfaceLogService);
    }

    static Stream<String> blankFlightNos() {
        return Stream.of(null, "", "  ");
    }

    @Test
    @DisplayName("요청 주소를 만들지 못하면(키 형식 이상 등) 확인 불가이고, 주소가 든 예외 메시지를 남기지 않는다")
    void unknownWhenRequestUriCannotBeBuilt() {
        String badKey = "Bad Key%zz";
        KacFlightClient client = new KacFlightClient(builder.build(), interfaceLogService, badKey, "GMP");

        FlightStatusResponse result = client.findFlightStatus("KE1013");

        assertThat(result.getStatus()).isEqualTo(FlightStatus.UNKNOWN);
        server.verify(); // 요청은 나가지 않았다
        verifyLog("opsFlightNo=KE1013", "ERROR", false);
        assertThat(logs.list).isNotEmpty().allSatisfy(event -> {
            assertThat(event.getFormattedMessage()).doesNotContain(badKey);
            assertThat(event.getThrowableProxy()).isNull();
        });
    }

    // ===== 우리 코드의 버그 =====

    @Test
    @DisplayName("응답을 받은 뒤 우리 코드에서 예외가 나면 체크인을 막지 않도록 확인 불가로 돌려주고, ERROR 로그에 스택 트레이스를 남긴다")
    void unknownAndErrorLogOnBugAfterResponse() throws IOException {
        respond(withSuccess(sample("kac/kac-sample-single.json"), MediaType.APPLICATION_JSON));
        KacFlightClient buggyClient = new KacFlightClient(builder.build(), interfaceLogService, SERVICE_KEY, "GMP") {
            @Override
            Interpretation interpret(KacFlightResponse response, String opsFlightNo) {
                throw new IllegalStateException("해석 코드 버그");
            }
        };

        FlightStatusResponse result = buggyClient.findFlightStatus("KE1013");

        assertThat(result.getStatus()).isEqualTo(FlightStatus.UNKNOWN);
        verifyLog("opsFlightNo=KE1013", "ERROR", false);
        assertThat(logs.list).anySatisfy(event -> {
            assertThat(event.getLevel()).isEqualTo(Level.ERROR);
            assertThat(event.getThrowableProxy()).isNotNull();
            assertThat(ThrowableProxyUtil.asString(event.getThrowableProxy()))
                    .contains("IllegalStateException", "해석 코드 버그", "KacFlightClientTest");
        });
    }

    @Test
    @DisplayName("연계 로그 저장에 실패해도 운항 상태는 그대로 돌려준다")
    void returnsStatusEvenIfLogSaveFails() throws IOException {
        respond(withSuccess(sample("kac/kac-sample-single.json"), MediaType.APPLICATION_JSON));
        doThrow(new DataAccessResourceFailureException("DB 연결 실패"))
                .when(interfaceLogService).save(anyString(), anyString(), anyString(), anyBoolean(), anyLong());

        assertThat(kacFlightClient.findFlightStatus("KE1013").getStatus()).isEqualTo(FlightStatus.NORMAL);
    }

    private void respond(ResponseCreator response) {
        server.expect(requestTo(URL)).andRespond(response);
    }

    private void assertNoServiceKeyInLogs() {
        for (ILoggingEvent event : logs.list) {
            assertThat(event.getFormattedMessage()).doesNotContain(SERVICE_KEY);
            if (event.getThrowableProxy() != null) {
                assertThat(ThrowableProxyUtil.asString(event.getThrowableProxy())).doesNotContain(SERVICE_KEY);
            }
        }
    }

    private void verifyLog(String summary, String resultCode, boolean success) {
        verify(interfaceLogService).save(eq(INTERFACE_NAME), eq(summary), eq(resultCode), eq(success), anyLong());
    }

    private String sample(String path) throws IOException {
        try (InputStream in = getClass().getClassLoader().getResourceAsStream(path)) {
            return new String(in.readAllBytes(), StandardCharsets.UTF_8);
        }
    }

    // 실제 응답과 같은 구조의 KE1013 김포 출발편 한 건
    private String itemJson(String rmkKor, String etdJson) {
        return """
                {"response":{"header":{"resultCode":"00","resultMsg":"NORMAL SERVICE."},
                 "body":{"numOfRows":10,"pageNo":1,"totalCount":1,"items":{"item":[
                  {"airFln":"KE1013","io":"O","airport":"GMP","city":"CJU","line":"국내",
                   "std":"0630","etd":%s,"rmkKor":"%s","rmkEng":""}]}}}}
                """.formatted(etdJson, rmkKor);
    }
}
