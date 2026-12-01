package com.example.airport_kiosk.airline.client;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.assertj.core.api.Assertions.catchThrowableOfType;
import static org.mockito.ArgumentMatchers.anyBoolean;
import static org.mockito.ArgumentMatchers.anyLong;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.doThrow;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.verify;
import static org.springframework.test.web.client.match.MockRestRequestMatchers.content;
import static org.springframework.test.web.client.match.MockRestRequestMatchers.method;
import static org.springframework.test.web.client.match.MockRestRequestMatchers.requestTo;
import static org.springframework.test.web.client.response.MockRestResponseCreators.withBadRequest;
import static org.springframework.test.web.client.response.MockRestResponseCreators.withException;
import static org.springframework.test.web.client.response.MockRestResponseCreators.withResourceNotFound;
import static org.springframework.test.web.client.response.MockRestResponseCreators.withServerError;
import static org.springframework.test.web.client.response.MockRestResponseCreators.withSuccess;

import ch.qos.logback.classic.Level;
import ch.qos.logback.classic.Logger;
import ch.qos.logback.classic.spi.ILoggingEvent;
import ch.qos.logback.classic.spi.ThrowableProxyUtil;
import ch.qos.logback.core.read.ListAppender;
import com.example.airport_kiosk.common.exception.BusinessException;
import com.example.airport_kiosk.common.exception.ErrorCode;
import com.example.airport_kiosk.interfacelog.service.InterfaceLogService;
import java.io.ByteArrayInputStream;
import java.io.IOException;
import java.io.InputStream;
import java.io.PrintWriter;
import java.io.SequenceInputStream;
import java.io.StringWriter;
import java.net.ConnectException;
import java.net.SocketTimeoutException;
import java.nio.charset.StandardCharsets;
import java.time.LocalDateTime;
import java.util.Map;
import java.util.stream.Collectors;
import java.util.stream.Stream;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.Arguments;
import org.junit.jupiter.params.provider.MethodSource;
import org.junit.jupiter.params.provider.ValueSource;
import org.slf4j.LoggerFactory;
import org.springframework.dao.DataAccessResourceFailureException;
import org.springframework.http.HttpMethod;
import org.springframework.http.HttpStatus;
import org.springframework.http.MediaType;
import org.springframework.mock.http.client.MockClientHttpResponse;
import org.springframework.test.web.client.MockRestServiceServer;
import org.springframework.test.web.client.ResponseActions;
import org.springframework.test.web.client.ResponseCreator;
import org.springframework.web.client.RestClient;

class AirlineClientTest {

    // 성이 주소(쿼리 문자열)에 남지 않도록 주소에는 값을 넣지 않는다
    private static final String URL = "http://airline.test/reservations/search";
    private static final String BODY = """
            {"pnr":"ABC123","lastName":"KIM","firstName":"MINSU","baggageAllowanceKg":23,"flightId":1,
             "flightNo":"ZZ101","depAirport":"ICN","arrAirport":"NRT","depTime":"2026-11-25T22:45:55","gate":"12"}
            """;

    private final InterfaceLogService interfaceLogService = mock(InterfaceLogService.class);
    private final Logger logger = (Logger) LoggerFactory.getLogger(AirlineClient.class);
    private final ListAppender<ILoggingEvent> logs = new ListAppender<>();
    private MockRestServiceServer server;
    private AirlineClient airlineClient;

    @BeforeEach
    void setUp() {
        RestClient.Builder builder = RestClient.builder().baseUrl("http://airline.test");
        server = MockRestServiceServer.bindTo(builder).build();
        airlineClient = new AirlineClient(builder.build(), interfaceLogService);
        logs.start();
        logger.addAppender(logs);
    }

    @AfterEach
    void removeAppender() {
        logger.detachAppender(logs);
    }

    @Test
    @DisplayName("예약 조회에 성공하면 예약을 돌려주고 성공 로그를 남긴다")
    void returnsReservation() {
        server.expect(requestTo(URL)).andRespond(withSuccess(BODY, MediaType.APPLICATION_JSON));

        AirlineReservation reservation = airlineClient.findReservation("ABC123", "KIM");

        assertThat(reservation.getPnr()).isEqualTo("ABC123");
        assertThat(reservation.getFlightNo()).isEqualTo("ZZ101");
        assertThat(reservation.getBaggageAllowanceKg()).isEqualTo(23);
        assertThat(reservation.getDepTime()).isEqualTo(LocalDateTime.of(2026, 11, 25, 22, 45, 55));
        verifyLog("200", true);
    }

    // 가상 항공사가 '예약 없음'일 때 보내는 본문 (MockAirlineController)
    private static final String RESERVATION_NOT_FOUND_BODY =
            "{\"code\":\"RESERVATION_NOT_FOUND\",\"message\":\"예약을 찾을 수 없습니다.\"}";

    @Test
    @DisplayName("항공사가 '예약 없음'(RESERVATION_NOT_FOUND)으로 404를 주면 RESERVATION_NOT_FOUND가 발생하고 연계는 성공으로 기록한다")
    void throwsNotFound() {
        assertErrorCode(withResourceNotFound().body(RESERVATION_NOT_FOUND_BODY).contentType(MediaType.APPLICATION_JSON),
                ErrorCode.RESERVATION_NOT_FOUND);
        verifyLog("404", true);
    }

    // 항공사 주소를 잘못 설정하면 '예약 없음'이 아닌 404가 온다. 예약이 없다고 안내하면 승객이 잘못 입력한 줄 알게 된다
    @ParameterizedTest(name = "{0}")
    @DisplayName("'예약 없음'이 아닌 404(주소 없음 등)는 AIRLINE_ERROR가 발생하고 실패로 기록한다")
    @MethodSource("notFoundBodiesOtherThanReservation")
    void throwsAirlineErrorOnOtherNotFound(String name, ResponseCreator response) {
        assertErrorCode(response, ErrorCode.AIRLINE_ERROR);
        verifyLog("404", false);
    }

    static Stream<Arguments> notFoundBodiesOtherThanReservation() {
        return Stream.of(
                Arguments.of("본문 없음", withResourceNotFound()),
                Arguments.of("Spring 기본 오류 본문", withResourceNotFound().contentType(MediaType.APPLICATION_JSON)
                        .body("{\"timestamp\":\"2026-12-02T00:00:00Z\",\"status\":404,\"error\":\"Not Found\",\"path\":\"/mock-airline/nope\"}")),
                Arguments.of("다른 오류 코드", withResourceNotFound().contentType(MediaType.APPLICATION_JSON)
                        .body("{\"code\":\"NOT_FOUND\",\"message\":\"입력값을 확인해 주세요.\"}")),
                Arguments.of("HTML 본문", withResourceNotFound().contentType(MediaType.TEXT_HTML)
                        .body("<html><body>Not Found</body></html>")));
    }

    @Test
    @DisplayName("'예약 없음'이 아닌 404는 이유만 남기고 응답 본문은 서버 로그에 남기지 않는다")
    void logsOtherNotFoundWithoutBody() {
        assertErrorCode(withResourceNotFound().contentType(MediaType.TEXT_HTML).body("<html>SECRETBODY KIM</html>"),
                ErrorCode.AIRLINE_ERROR);

        assertThat(logs.list).extracting(ILoggingEvent::getLevel).containsExactly(Level.WARN);
        assertThat(loggedText()).contains("404", "예약 없음 응답이 아님").doesNotContain("SECRETBODY", "KIM");
    }

    @Test
    @DisplayName("항공사 서버 오류면 AIRLINE_ERROR가 발생하고 실패로 기록한다")
    void throwsAirlineErrorOnServerError() {
        assertErrorCode(withServerError(), ErrorCode.AIRLINE_ERROR);
        verifyLog("500", false);
    }

    @Test
    @DisplayName("응답이 늦으면 AIRLINE_TIMEOUT이 발생하고 실패로 기록한다")
    void throwsTimeout() {
        assertErrorCode(withException(new SocketTimeoutException("Read timed out")), ErrorCode.AIRLINE_TIMEOUT);
        verifyLog("TIMEOUT", false);
    }

    @Test
    @DisplayName("연결할 수 없으면 AIRLINE_ERROR가 발생하고 실패로 기록한다")
    void throwsAirlineErrorOnConnectionFailure() {
        assertErrorCode(withException(new ConnectException("Connection refused")), ErrorCode.AIRLINE_ERROR);
        verifyLog("ERROR", false);
    }

    @Test
    @DisplayName("응답 본문을 해석할 수 없으면 AIRLINE_ERROR가 발생하고 실패로 기록한다")
    void throwsAirlineErrorOnInvalidBody() {
        assertErrorCode(withSuccess("not json", MediaType.APPLICATION_JSON), ErrorCode.AIRLINE_ERROR);
        verifyLog("ERROR", false);
    }

    @ParameterizedTest(name = "{0}")
    @DisplayName("응답의 Content-Type 형식이 잘못되면 AIRLINE_ERROR가 발생하고 실패로 기록한다")
    @ValueSource(strings = {"not-a-type", "application/", "application/json; charset=nope"})
    void throwsAirlineErrorOnInvalidContentType(String contentType) {
        assertErrorCode(withContentType(contentType), ErrorCode.AIRLINE_ERROR);
        verifyLog("ERROR", false);
    }

    // 형식은 맞지만 해석할 수 없는 Content-Type. RestClientException으로 처리되는 경우가 바뀌지 않게 남겨 둔다
    @ParameterizedTest(name = "{0}")
    @DisplayName("응답의 Content-Type을 해석할 수 없으면 AIRLINE_ERROR가 발생하고 실패로 기록한다")
    @ValueSource(strings = {"text/html"})
    void throwsAirlineErrorOnUnreadableContentType(String contentType) {
        assertErrorCode(withContentType(contentType), ErrorCode.AIRLINE_ERROR);
        verifyLog("ERROR", false);
    }

    @Test
    @DisplayName("Content-Type 형식이 잘못되면 예외 종류만 남기고 헤더 값은 남기지 않는다")
    void logsInvalidContentTypeWithoutValue() {
        assertErrorCode(withContentType("application/json; charset=SECRETBODY"), ErrorCode.AIRLINE_ERROR);

        assertThat(logs.list).extracting(ILoggingEvent::getLevel).containsExactly(Level.WARN);
        assertThat(loggedText()).contains("InvalidMediaTypeException").doesNotContain("SECRETBODY", "KIM");
    }

    @ParameterizedTest(name = "{0}")
    @DisplayName("출발 시각(depTime)이 없으면 AIRLINE_ERROR가 발생하고 실패로 기록한다")
    @MethodSource("bodiesWithoutDepTime")
    void throwsAirlineErrorWhenDepTimeMissing(String name, String body) {
        assertErrorCode(withSuccess(body, MediaType.APPLICATION_JSON), ErrorCode.AIRLINE_ERROR);
        verifyLog("ERROR", false);
    }

    static Stream<Arguments> bodiesWithoutDepTime() {
        return Stream.of(
                Arguments.of("depTime 없음", BODY.replace(",\"depTime\":\"2026-11-25T22:45:55\"", "")),
                Arguments.of("depTime이 null", BODY.replace("\"2026-11-25T22:45:55\"", "null")));
    }

    // 0kg으로 들어오면 백드랍에서 모든 수하물이 거절되므로, 필드 타입이나 라이브러리 설정이 바뀌어도 이 동작을 지킨다
    @ParameterizedTest(name = "{0}")
    @DisplayName("무료 수하물 허용량(baggageAllowanceKg)이 없으면 AIRLINE_ERROR가 발생하고 실패로 기록한다")
    @MethodSource("bodiesWithoutBaggageAllowance")
    void throwsAirlineErrorWhenBaggageAllowanceMissing(String name, String body) {
        assertErrorCode(withSuccess(body, MediaType.APPLICATION_JSON), ErrorCode.AIRLINE_ERROR);
        verifyLog("ERROR", false);
    }

    static Stream<Arguments> bodiesWithoutBaggageAllowance() {
        return Stream.of(
                Arguments.of("baggageAllowanceKg 없음", BODY.replace("\"baggageAllowanceKg\":23,", "")),
                Arguments.of("baggageAllowanceKg가 null", BODY.replace("\"baggageAllowanceKg\":23", "\"baggageAllowanceKg\":null")));
    }

    // 좌석 조회·배정에 쓰는 값이라 없으면 업무를 진행할 수 없다
    @ParameterizedTest(name = "{0}")
    @DisplayName("항공편 ID(flightId)가 없으면 AIRLINE_ERROR가 발생하고 실패로 기록한다")
    @MethodSource("bodiesWithoutFlightId")
    void throwsAirlineErrorWhenFlightIdMissing(String name, String body) {
        assertErrorCode(withSuccess(body, MediaType.APPLICATION_JSON), ErrorCode.AIRLINE_ERROR);
        verifyLog("ERROR", false);
    }

    static Stream<Arguments> bodiesWithoutFlightId() {
        return Stream.of(
                Arguments.of("flightId 없음", BODY.replace("\"flightId\":1,", "")),
                Arguments.of("flightId가 null", BODY.replace("\"flightId\":1", "\"flightId\":null")));
    }

    // 체크인 때 DB(SEAT·CHECKIN·BOARDING_PASS)의 NOT NULL 컬럼에 저장하는 값이다. Oracle은 빈 문자열을 NULL로 저장한다
    @ParameterizedTest(name = "{0}")
    @DisplayName("체크인 때 저장하는 값(pnr, lastName, firstName, gate)이 없거나 비어 있으면 AIRLINE_ERROR가 발생하고 실패로 기록한다")
    @MethodSource("bodiesWithoutStoredValue")
    void throwsAirlineErrorWhenStoredValueMissing(String name, String body) {
        assertErrorCode(withSuccess(body, MediaType.APPLICATION_JSON), ErrorCode.AIRLINE_ERROR);
        verifyLog("ERROR", false);
    }

    static Stream<Arguments> bodiesWithoutStoredValue() {
        Map<String, String> values = Map.of("pnr", "ABC123", "lastName", "KIM", "firstName", "MINSU", "gate", "12");
        Stream<Arguments> nullOrBlank = values.entrySet().stream().flatMap(entry -> {
            String original = "\"" + entry.getKey() + "\":\"" + entry.getValue() + "\"";
            return Stream.of(
                    Arguments.of(entry.getKey() + "이 null", BODY.replace(original, "\"" + entry.getKey() + "\":null")),
                    Arguments.of(entry.getKey() + "이 빈 문자열", BODY.replace(original, "\"" + entry.getKey() + "\":\"\"")),
                    Arguments.of(entry.getKey() + "이 공백", BODY.replace(original, "\"" + entry.getKey() + "\":\" \"")));
        });
        return Stream.concat(nullOrBlank, Stream.of(Arguments.of("gate 없음", BODY.replace(",\"gate\":\"12\"", ""))));
    }

    @Test
    @DisplayName("게이트가 없으면 빠진 값의 이름만 남기고 응답 본문(이름)은 남기지 않는다")
    void logsMissingGateWithoutBody() {
        assertErrorCode(withSuccess(BODY.replace(",\"gate\":\"12\"", ""), MediaType.APPLICATION_JSON),
                ErrorCode.AIRLINE_ERROR);

        assertThat(logs.list).extracting(ILoggingEvent::getLevel).containsExactly(Level.WARN);
        assertThat(loggedText()).contains("ERROR", "gate").doesNotContain("KIM", "MINSU");
    }

    @Test
    @DisplayName("항공편 ID가 없으면 빠진 값의 이름만 남기고 응답 본문은 남기지 않는다")
    void logsMissingFlightIdWithoutBody() {
        assertErrorCode(withSuccess(BODY.replace("\"flightId\":1,", ""), MediaType.APPLICATION_JSON),
                ErrorCode.AIRLINE_ERROR);

        assertThat(logs.list).extracting(ILoggingEvent::getLevel).containsExactly(Level.WARN);
        assertThat(loggedText()).contains("ERROR", "flightId").doesNotContain("KIM");
    }

    @Test
    @DisplayName("출발 시각이 없으면 빠진 값의 이름만 남기고 응답 본문은 남기지 않는다")
    void logsMissingDepTimeWithoutBody() {
        assertErrorCode(withSuccess(bodyWithoutDepTime("KIM"), MediaType.APPLICATION_JSON), ErrorCode.AIRLINE_ERROR);

        assertThat(logs.list).extracting(ILoggingEvent::getLevel).containsExactly(Level.WARN);
        assertThat(loggedText()).contains("ERROR", "depTime").doesNotContain("KIM");
    }

    @Test
    @DisplayName("응답의 예약번호가 요청한 예약번호와 다르면 AIRLINE_ERROR가 발생하고 실패로 기록한다")
    void throwsAirlineErrorWhenPnrMismatch() {
        assertErrorCode(withSuccess(BODY.replace("\"pnr\":\"ABC123\"", "\"pnr\":\"ZZZ999\""), MediaType.APPLICATION_JSON),
                ErrorCode.AIRLINE_ERROR);

        verifyLog("ERROR", false);
    }

    @Test
    @DisplayName("예약번호가 다르면 이유만 남기고 두 예약번호와 응답 본문(이름)은 서버 로그에 남기지 않는다")
    void logsPnrMismatchWithoutValues() {
        assertErrorCode(withSuccess(BODY.replace("\"pnr\":\"ABC123\"", "\"pnr\":\"ZZZ999\""), MediaType.APPLICATION_JSON),
                ErrorCode.AIRLINE_ERROR);

        assertThat(logs.list).extracting(ILoggingEvent::getLevel).containsExactly(Level.WARN);
        assertThat(loggedText()).contains("ERROR", "pnr 불일치").doesNotContain("ZZZ999", "ABC123", "KIM", "MINSU");
    }

    // 키오스크가 저장하는 컬럼 크기(schema.sql): CHECKIN.last_name·first_name VARCHAR2(50), BOARDING_PASS.gate VARCHAR2(5)
    // Oracle은 길이를 바이트로 세므로(NLS_LENGTH_SEMANTICS=BYTE, AL32UTF8) 한글 17자(51바이트)도 넘는다
    @ParameterizedTest(name = "{0}")
    @DisplayName("저장할 값이 컬럼 크기를 넘거나 허용량이 음수면 AIRLINE_ERROR가 발생하고 실패로 기록한다")
    @MethodSource("bodiesOutOfRange")
    void throwsAirlineErrorWhenValueOutOfRange(String name, String body) {
        assertErrorCode(withSuccess(body, MediaType.APPLICATION_JSON), ErrorCode.AIRLINE_ERROR);
        verifyLog("ERROR", false);
    }

    static Stream<Arguments> bodiesOutOfRange() {
        return Stream.of(
                Arguments.of("lastName 51바이트", BODY.replace("\"lastName\":\"KIM\"", "\"lastName\":\"" + "A".repeat(51) + "\"")),
                Arguments.of("firstName 51바이트", BODY.replace("\"firstName\":\"MINSU\"", "\"firstName\":\"" + "A".repeat(51) + "\"")),
                Arguments.of("firstName 한글 17자(51바이트)", BODY.replace("\"firstName\":\"MINSU\"", "\"firstName\":\"" + "가".repeat(17) + "\"")),
                Arguments.of("gate 6자", BODY.replace("\"gate\":\"12\"", "\"gate\":\"123456\"")),
                Arguments.of("baggageAllowanceKg -1", BODY.replace("\"baggageAllowanceKg\":23", "\"baggageAllowanceKg\":-1")));
    }

    @ParameterizedTest(name = "{0}")
    @DisplayName("저장할 값이 컬럼 크기와 같거나 허용량이 0이면 그대로 돌려준다")
    @MethodSource("bodiesAtLimit")
    void returnsReservationWhenValueAtLimit(String name, String body) {
        server.expect(requestTo(URL)).andRespond(withSuccess(body, MediaType.APPLICATION_JSON));

        assertThat(airlineClient.findReservation("ABC123", "KIM")).isNotNull();
        verifyLog("200", true);
    }

    static Stream<Arguments> bodiesAtLimit() {
        return Stream.of(
                Arguments.of("lastName 50바이트", BODY.replace("\"lastName\":\"KIM\"", "\"lastName\":\"" + "A".repeat(50) + "\"")),
                Arguments.of("firstName 한글 16자(48바이트)", BODY.replace("\"firstName\":\"MINSU\"", "\"firstName\":\"" + "가".repeat(16) + "\"")),
                Arguments.of("gate 5자", BODY.replace("\"gate\":\"12\"", "\"gate\":\"12345\"")),
                Arguments.of("baggageAllowanceKg 0", BODY.replace("\"baggageAllowanceKg\":23", "\"baggageAllowanceKg\":0")));
    }

    @ParameterizedTest(name = "{0}")
    @DisplayName("값이 범위를 넘으면 필드 이름과 이유만 남기고 값과 이름은 서버 로그에 남기지 않는다")
    @MethodSource("outOfRangeLogs")
    void logsOutOfRangeWithoutValues(String cause, String body, String value) {
        assertErrorCode(withSuccess(body, MediaType.APPLICATION_JSON), ErrorCode.AIRLINE_ERROR);

        assertThat(logs.list).extracting(ILoggingEvent::getLevel).containsExactly(Level.WARN);
        assertThat(loggedText()).contains("ERROR", cause).doesNotContain(value, "KIM", "MINSU");
    }

    static Stream<Arguments> outOfRangeLogs() {
        return Stream.of(
                Arguments.of("gate 길이 초과", BODY.replace("\"gate\":\"12\"", "\"gate\":\"GATE99\""), "GATE99"),
                Arguments.of("baggageAllowanceKg 음수", BODY.replace("\"baggageAllowanceKg\":23", "\"baggageAllowanceKg\":-7"), "-7"));
    }

    @Test
    @DisplayName("응답 본문이 비어 있으면 AIRLINE_ERROR가 발생하고 실패로 기록한다")
    void throwsAirlineErrorOnEmptyBody() {
        assertErrorCode(withSuccess(), ErrorCode.AIRLINE_ERROR);
        verifyLog("ERROR", false);
    }

    @Test
    @DisplayName("연결에 실패하면 원인 예외를 서버 로그에 남기고 성은 남기지 않는다")
    void logsConnectionFailureCause() {
        assertErrorCode(withException(new ConnectException("Connection refused")), ErrorCode.AIRLINE_ERROR);

        assertThat(logs.list).extracting(ILoggingEvent::getLevel).containsExactly(Level.WARN);
        assertThat(loggedText()).contains("ERROR", "ConnectException: Connection refused").doesNotContain("KIM");
    }

    @Test
    @DisplayName("응답이 늦으면 원인 예외를 서버 로그에 남기고 성은 남기지 않는다")
    void logsTimeoutCause() {
        assertErrorCode(withException(new SocketTimeoutException("Read timed out")), ErrorCode.AIRLINE_TIMEOUT);

        assertThat(logs.list).extracting(ILoggingEvent::getLevel).containsExactly(Level.WARN);
        assertThat(loggedText()).contains("TIMEOUT", "SocketTimeoutException: Read timed out").doesNotContain("KIM");
    }

    @Test
    @DisplayName("항공사 서버 오류면 상태 코드만 남기고 응답 본문은 남기지 않는다")
    void logsStatusWithoutBody() {
        assertErrorCode(withServerError().body("error for KIM"), ErrorCode.AIRLINE_ERROR);

        assertThat(logs.list).extracting(ILoggingEvent::getLevel).containsExactly(Level.WARN);
        assertThat(loggedText()).contains("500", "InternalServerError").doesNotContain("KIM");
    }

    @Test
    @DisplayName("응답을 해석할 수 없으면 예외 종류만 남기고 응답 본문은 남기지 않는다")
    void logsParseFailureWithoutBody() {
        assertErrorCode(withSuccess("{\"flightId\":\"KIM\"}", MediaType.APPLICATION_JSON), ErrorCode.AIRLINE_ERROR);

        assertThat(logs.list).extracting(ILoggingEvent::getLevel).containsExactly(Level.WARN);
        assertThat(loggedText()).contains("InvalidFormatException").doesNotContain("KIM");
    }

    @Test
    @DisplayName("응답 본문이 비어 있으면 그 사실을 서버 로그에 남긴다")
    void logsEmptyBody() {
        assertErrorCode(withSuccess(), ErrorCode.AIRLINE_ERROR);

        assertThat(logs.list).extracting(ILoggingEvent::getLevel).containsExactly(Level.WARN);
        assertThat(loggedText()).contains("본문이 비어 있음");
    }

    @Test
    @DisplayName("예약이 없는 것은 장애가 아니므로 서버 로그에 경고를 남기지 않는다")
    void doesNotWarnOnNotFound() {
        assertErrorCode(withResourceNotFound().body(RESERVATION_NOT_FOUND_BODY).contentType(MediaType.APPLICATION_JSON),
                ErrorCode.RESERVATION_NOT_FOUND);

        assertThat(logs.list).isEmpty();
    }

    @ParameterizedTest(name = "{0}")
    @DisplayName("응답을 받은 뒤의 오류는 원인 예외를 담지 않아 응답 본문이 예외에 남지 않는다")
    @MethodSource("responsesWithName")
    void doesNotKeepCauseAfterResponse(String name, ResponseCreator response) {
        BusinessException e = catchBusinessException(response);

        assertThat(e.getCause()).isNull();
        assertThat(stackTraceOf(e)).doesNotContain("SECRETBODY");
    }

    static Stream<Arguments> responsesWithName() {
        return Stream.of(
                Arguments.of("404", withResourceNotFound().body("SECRETBODY")),
                Arguments.of("400", withBadRequest().body("SECRETBODY")),
                Arguments.of("500", withServerError().body("SECRETBODY")),
                Arguments.of("JSON 아님", withSuccess("SECRETBODY", MediaType.APPLICATION_JSON)),
                Arguments.of("타입이 다른 JSON", withSuccess("{\"flightId\":\"SECRETBODY\"}", MediaType.APPLICATION_JSON)),
                Arguments.of("잘못된 Content-Type", withContentType("application/json; charset=SECRETBODY")),
                Arguments.of("depTime 없음", withSuccess(bodyWithoutDepTime("SECRETBODY"), MediaType.APPLICATION_JSON)));
    }

    // 출발 시각이 빠진 정상 형식의 본문. 성 자리에 원하는 값을 넣는다
    private static String bodyWithoutDepTime(String lastName) {
        return BODY.replace(",\"depTime\":\"2026-11-25T22:45:55\"", "").replace("\"KIM\"", "\"" + lastName + "\"");
    }

    // 지정한 Content-Type 헤더를 가진 200 응답
    private static ResponseCreator withContentType(String contentType) {
        return withSuccess().body(BODY).header("Content-Type", contentType);
    }

    @Test
    @DisplayName("본문을 읽다가 늦어지면 AIRLINE_TIMEOUT이 발생하고 원인 예외는 담지 않는다")
    void throwsTimeoutWithoutCauseWhenBodyIsSlow() {
        BusinessException e = catchBusinessException(respondWithSlowBody());

        assertThat(e.getErrorCode()).isEqualTo(ErrorCode.AIRLINE_TIMEOUT);
        assertThat(e.getCause()).isNull();
        assertThat(stackTraceOf(e)).doesNotContain("SECRETBODY");
        assertThat(loggedText()).contains("TIMEOUT", "SocketTimeoutException").doesNotContain("SECRETBODY", "KIM");
        verifyLog("TIMEOUT", false);
    }

    @Test
    @DisplayName("통신 실패는 응답 본문이 없으므로 원인 예외를 담는다")
    void keepsCauseOnCommunicationFailure() {
        BusinessException connect = catchBusinessException(withException(new ConnectException("Connection refused")));
        assertThat(connect).hasRootCauseInstanceOf(ConnectException.class);

        server.reset();
        BusinessException timeout = catchBusinessException(withException(new SocketTimeoutException("Read timed out")));
        assertThat(timeout).hasRootCauseInstanceOf(SocketTimeoutException.class);
    }

    @Test
    @DisplayName("로그 저장에 실패해도 예약은 돌려준다")
    void returnsReservationEvenIfLogFails() {
        server.expect(requestTo(URL)).andRespond(withSuccess(BODY, MediaType.APPLICATION_JSON));
        doThrow(new DataAccessResourceFailureException("DB 연결 실패"))
                .when(interfaceLogService).save(anyString(), anyString(), anyString(), anyBoolean(), anyLong());

        assertThat(airlineClient.findReservation("ABC123", "KIM").getPnr()).isEqualTo("ABC123");
    }

    @Test
    @DisplayName("예약번호와 성은 주소가 아니라 POST 요청 본문에 JSON으로 담아 보낸다")
    void sendsLastNameInBody() {
        expectSearch("ABC123", "KIM").andRespond(withSuccess(BODY, MediaType.APPLICATION_JSON));

        airlineClient.findReservation("ABC123", "KIM");

        server.verify();
    }

    @Test
    @DisplayName("성에 특수문자가 있어도 본문에 그대로 담아 보낸다")
    void sendsSpecialCharactersInBody() {
        expectSearch("ABC123", "O'NEIL&x=1").andRespond(withSuccess(BODY, MediaType.APPLICATION_JSON));

        airlineClient.findReservation("ABC123", "O'NEIL&x=1");

        server.verify();
    }

    // 주소에 쿼리 문자열이 없고, POST 본문이 정확히 { pnr, lastName }인 요청만 받는다
    private ResponseActions expectSearch(String pnr, String lastName) {
        String body = "{\"pnr\":\"" + pnr + "\",\"lastName\":\"" + lastName + "\"}";
        return server.expect(requestTo(URL))
                .andExpect(method(HttpMethod.POST))
                .andExpect(content().contentType(MediaType.APPLICATION_JSON))
                .andExpect(content().json(body, true));
    }

    // 로그 문구와 예외 내용(원인 포함)을 합친 문자열
    private String loggedText() {
        return logs.list.stream()
                .map(event -> event.getFormattedMessage() + ThrowableProxyUtil.asString(event.getThrowableProxy()))
                .collect(Collectors.joining());
    }

    // 본문의 앞부분만 보낸 뒤 시간 초과가 나는 응답
    private ResponseCreator respondWithSlowBody() {
        InputStream firstPart = new ByteArrayInputStream("{\"lastName\":\"SECRETBODY\",".getBytes(StandardCharsets.UTF_8));
        InputStream timeout = new InputStream() {
            @Override
            public int read() throws IOException {
                throw new SocketTimeoutException("Read timed out");
            }
        };
        return request -> {
            MockClientHttpResponse response =
                    new MockClientHttpResponse(new SequenceInputStream(firstPart, timeout), HttpStatus.OK);
            response.getHeaders().setContentType(MediaType.APPLICATION_JSON);
            return response;
        };
    }

    private BusinessException catchBusinessException(ResponseCreator response) {
        server.expect(requestTo(URL)).andRespond(response);
        return catchThrowableOfType(BusinessException.class, () -> airlineClient.findReservation("ABC123", "KIM"));
    }

    // 예외가 처리되지 않았을 때 서버가 기록하는 내용 (원인 포함)
    private String stackTraceOf(Throwable e) {
        StringWriter writer = new StringWriter();
        e.printStackTrace(new PrintWriter(writer));
        return writer.toString();
    }

    private void assertErrorCode(ResponseCreator response, ErrorCode expected) {
        server.expect(requestTo(URL)).andRespond(response);

        assertThatThrownBy(() -> airlineClient.findReservation("ABC123", "KIM"))
                .isInstanceOfSatisfying(BusinessException.class,
                        e -> assertThat(e.getErrorCode()).isEqualTo(expected));
    }

    // 요청 요약에 PNR만 남고 이름은 남지 않는 것도 함께 확인한다
    private void verifyLog(String resultCode, boolean success) {
        verify(interfaceLogService)
                .save(eq("AIRLINE_RESERVATION"), eq("pnr=ABC123"), eq(resultCode), eq(success), anyLong());
    }
}
