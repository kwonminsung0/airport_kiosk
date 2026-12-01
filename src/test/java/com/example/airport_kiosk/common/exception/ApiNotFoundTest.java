package com.example.airport_kiosk.common.exception;

import static org.assertj.core.api.Assertions.assertThat;

import java.net.URI;
import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.test.web.server.LocalServerPort;
import org.springframework.test.context.ActiveProfiles;

// 컨트롤러를 찾지 못한 요청은 서버의 오류 페이지(/error)까지 거쳐야 실제 응답이 나오므로, MockMvc 대신 실제 포트로 요청한다
@SpringBootTest(webEnvironment = SpringBootTest.WebEnvironment.RANDOM_PORT)
@ActiveProfiles("test")
class ApiNotFoundTest {

    private final HttpClient httpClient = HttpClient.newHttpClient();

    @LocalServerPort
    private int port;

    @ParameterizedTest(name = "{0} {1} → {2}")
    @DisplayName("/api/ 아래의 없는 주소나 지원하지 않는 메서드는 { code, message } 형식으로 응답한다")
    @CsvSource({
            "GET, /api/nope, 404, NOT_FOUND",
            "POST, /api/checkin/nope, 404, NOT_FOUND",
            "GET, /api/checkin, 405, METHOD_NOT_ALLOWED",
            "DELETE, /api/checkin/boarding-passes/K3M8Q2TX7A, 405, METHOD_NOT_ALLOWED"
    })
    void respondsWithErrorFormat(String method, String path, int expectedStatus, String expectedCode) throws Exception {
        HttpResponse<String> response = send(method, path);

        assertThat(response.statusCode()).isEqualTo(expectedStatus);
        assertThat(response.headers().firstValue("Content-Type")).hasValueSatisfying(
                type -> assertThat(type).startsWith("application/json"));
        assertThat(response.body()).isEqualTo(
                "{\"code\":\"" + expectedCode + "\",\"message\":\"" + ErrorCode.INVALID_INPUT.getMessage() + "\"}");
    }

    @Test
    @DisplayName("405 응답에는 쓸 수 있는 메서드를 Allow 헤더로 알려 준다")
    void tellsAllowedMethodsOn405() throws Exception {
        HttpResponse<String> response = send("GET", "/api/checkin");

        assertThat(response.statusCode()).isEqualTo(405);
        assertThat(response.headers().firstValue("Allow")).hasValue("POST");
    }

    @Test
    @DisplayName("/api/가 아닌 없는 주소(화면)는 이 형식을 쓰지 않고 그대로 404를 응답한다")
    void leavesNonApiPathsAsIs() throws Exception {
        HttpResponse<String> response = send("GET", "/checkin/nope.html");

        assertThat(response.statusCode()).isEqualTo(404);
        assertThat(response.body()).doesNotContain("\"code\"");
    }

    private HttpResponse<String> send(String method, String path) throws Exception {
        HttpRequest request = HttpRequest.newBuilder(URI.create("http://localhost:" + port + path))
                .method(method, HttpRequest.BodyPublishers.ofString("{}"))
                .header("Content-Type", "application/json")
                .build();
        return httpClient.send(request, HttpResponse.BodyHandlers.ofString());
    }
}
