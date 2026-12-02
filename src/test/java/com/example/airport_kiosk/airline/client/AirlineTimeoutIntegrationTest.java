package com.example.airport_kiosk.airline.client;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import com.example.airport_kiosk.common.config.RestClientConfig;
import com.example.airport_kiosk.common.exception.BusinessException;
import com.example.airport_kiosk.common.exception.ErrorCode;
import com.example.airport_kiosk.interfacelog.service.InterfaceLogService;
import java.time.Duration;
import java.util.Map;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.test.web.server.LocalServerPort;
import org.springframework.http.HttpStatus;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.test.context.ActiveProfiles;
import org.springframework.web.client.RestClient;

// 가상 항공사가 실제로 늦게 응답할 때(지연 4000ms > 읽기 타임아웃 3s) 연계 클라이언트가 끊고 실패를 기록하는지 확인한다
@SpringBootTest(webEnvironment = SpringBootTest.WebEnvironment.RANDOM_PORT,
        properties = "mock.airline.delay-ms=4000")
@ActiveProfiles("test")
class AirlineTimeoutIntegrationTest {

    @LocalServerPort
    private int port;

    @Value("${mock.airline.delay-ms}")
    private long delayMs;

    @Value("${airline.connect-timeout}")
    private Duration connectTimeout;

    @Value("${airline.read-timeout}")
    private Duration readTimeout;

    @Autowired
    private InterfaceLogService interfaceLogService;

    @Autowired
    private JdbcTemplate jdbcTemplate;

    private AirlineClient airlineClient;

    @BeforeEach
    void setUp() {
        jdbcTemplate.update("DELETE FROM INTERFACE_LOG");
        // 테스트 서버의 포트는 실행할 때 정해지므로 주소를 직접 넣고, 타임아웃은 application.yml 값을 그대로 쓴다
        RestClient restClient = new RestClientConfig().airlineRestClient(
                "http://localhost:" + port + "/mock-airline", connectTimeout, readTimeout);
        airlineClient = new AirlineClient(restClient, interfaceLogService);
    }

    @Test
    @DisplayName("가상 항공사의 응답 지연이 읽기 타임아웃보다 길면 504 AIRLINE_TIMEOUT이 발생하고 연계 로그에 실패(N)로 남는다")
    void timesOutWhenMockAirlineIsSlow() {
        // 전제: 지연이 타임아웃보다 길어야 이 테스트가 의미가 있다
        assertThat(Duration.ofMillis(delayMs)).isGreaterThan(readTimeout);

        assertThatThrownBy(() -> airlineClient.findReservation("ABC123", "KIM"))
                .isInstanceOfSatisfying(BusinessException.class, e -> {
                    assertThat(e.getErrorCode()).isEqualTo(ErrorCode.AIRLINE_TIMEOUT);
                    assertThat(e.getErrorCode().getStatus()).isEqualTo(HttpStatus.GATEWAY_TIMEOUT);
                });

        Map<String, Object> log = jdbcTemplate.queryForMap("SELECT * FROM INTERFACE_LOG");
        assertThat(log.get("RESULT_CODE")).isEqualTo("TIMEOUT");
        assertThat(log.get("SUCCESS_YN")).isEqualTo("N");
        // 가상 항공사가 끝까지 응답한 것이 아니라 타임아웃(3초)에서 끊겼는지: 3초 이상, 지연(4초)보다 짧다
        assertThat(((Number) log.get("ELAPSED_MS")).longValue())
                .isGreaterThanOrEqualTo(readTimeout.toMillis())
                .isLessThan(delayMs);
    }
}
