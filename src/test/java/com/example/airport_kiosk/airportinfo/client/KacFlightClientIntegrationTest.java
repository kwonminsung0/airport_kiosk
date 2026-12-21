package com.example.airport_kiosk.airportinfo.client;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import com.example.airport_kiosk.AirportKioskApplication;
import com.example.airport_kiosk.airportinfo.dto.FlightStatus;
import com.example.airport_kiosk.airportinfo.dto.FlightStatusResponse;
import com.example.airport_kiosk.common.config.RestClientConfig;
import com.example.airport_kiosk.interfacelog.service.InterfaceLogService;
import java.sql.Timestamp;
import java.time.Duration;
import java.time.LocalTime;
import java.util.Map;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;
import org.springframework.boot.builder.SpringApplicationBuilder;
import org.springframework.context.ConfigurableApplicationContext;
import org.springframework.core.env.Environment;
import org.springframework.jdbc.core.JdbcTemplate;

// KacFlightClient가 가상 공항공사 API를 실제 HTTP로 호출하는지 확인한다.
// 운항 상태는 시작할 때 설정으로 정해지므로, 경우마다 설정을 바꿔 애플리케이션을 새로 시작한다
class KacFlightClientIntegrationTest {

    // 실제 키가 아니다. .env에 실제 키가 있어도 테스트에서는 쓰지 않는다
    private static final String FAKE_KEY = "TestKey%2Babc%3D%3D";

    @ParameterizedTest(name = "{0} → {1}, 변경 시각 있음: {2}")
    @DisplayName("가상 공항공사의 상태 설정대로 운항 상태를 받고, 연계 로그에 00·성공으로 남긴다 (결항 글자는 가정한 값)")
    @CsvSource({
            "NORMAL, NORMAL, false",
            "DELAYED, DELAYED, true",
            "DELAYED_NO_TIME, DELAYED, false",
            "CANCELLED, CANCELLED, false"
    })
    void receivesConfiguredStatus(String mockStatus, FlightStatus expected, boolean hasChangedTime) {
        try (ConfigurableApplicationContext app = start("--mock.kac.status=" + mockStatus)) {
            FlightStatusResponse result = client(app).findFlightStatus("KE1013");

            assertThat(result.getStatus()).isEqualTo(expected);
            assertThat(result.getChangedTime()).isEqualTo(hasChangedTime ? depTime(app).plusMinutes(30) : null);
            Map<String, Object> log = interfaceLog(app);
            assertThat(log.get("INTERFACE_NAME")).isEqualTo("KAC_FLIGHT_STATUS");
            assertThat(log.get("REQUEST_SUMMARY")).isEqualTo("opsFlightNo=KE1013");
            assertThat(log.get("RESULT_CODE")).isEqualTo("00");
            assertThat(log.get("SUCCESS_YN")).isEqualTo("Y");
        }
    }

    @Test
    @DisplayName("없는 편명이면 확인 불가이고, 연계 로그에 결과 없음(00·실패)으로 남긴다")
    void unknownWhenFlightNotFound() {
        try (ConfigurableApplicationContext app = start()) {
            assertThat(client(app).findFlightStatus("KE9999").getStatus()).isEqualTo(FlightStatus.UNKNOWN);

            Map<String, Object> log = interfaceLog(app);
            assertThat(log.get("RESULT_CODE")).isEqualTo("00");
            assertThat(log.get("SUCCESS_YN")).isEqualTo("N");
        }
    }

    @Test
    @DisplayName("가상 공항공사의 응답 지연이 읽기 타임아웃(2초)보다 길면 끊고 확인 불가로 돌려주며, TIMEOUT·실패로 남긴다")
    void timesOutWhenMockKacIsSlow() {
        long delayMs = 3000;
        try (ConfigurableApplicationContext app = start("--mock.kac.delay-ms=" + delayMs)) {
            Duration readTimeout = app.getEnvironment().getRequiredProperty("kac.read-timeout", Duration.class);
            // 전제: 지연이 타임아웃보다 길어야 이 테스트가 의미가 있다
            assertThat(Duration.ofMillis(delayMs)).isGreaterThan(readTimeout);

            assertThat(client(app).findFlightStatus("KE1013").getStatus()).isEqualTo(FlightStatus.UNKNOWN);

            Map<String, Object> log = interfaceLog(app);
            assertThat(log.get("RESULT_CODE")).isEqualTo("TIMEOUT");
            assertThat(log.get("SUCCESS_YN")).isEqualTo("N");
            assertThat(((Number) log.get("ELAPSED_MS")).longValue())
                    .isGreaterThanOrEqualTo(readTimeout.toMillis())
                    .isLessThan(delayMs);
        }
    }

    @Test
    @DisplayName("mock.kac.status에 없는 값을 설정하면 애플리케이션이 시작되지 않는다")
    void failsToStartWithInvalidStatus() {
        assertThatThrownBy(() -> start("--mock.kac.status=DELAYD").close())
                .hasStackTraceContaining("MockKacStatus.DELAYD");
    }

    private ConfigurableApplicationContext start(String... args) {
        ConfigurableApplicationContext app = new SpringApplicationBuilder(AirportKioskApplication.class)
                .profiles("test")
                .properties("server.port=0")
                .run(args);
        app.getBean(JdbcTemplate.class).update("DELETE FROM INTERFACE_LOG");
        return app;
    }

    // 포트는 시작할 때 정해지므로 주소를 직접 넣고, 타임아웃은 application.yml 값을 그대로 쓴다
    private KacFlightClient client(ConfigurableApplicationContext app) {
        Environment env = app.getEnvironment();
        return new KacFlightClient(
                new RestClientConfig().kacRestClient(
                        "http://localhost:" + env.getRequiredProperty("local.server.port") + "/mock-kac",
                        env.getRequiredProperty("kac.connect-timeout", Duration.class),
                        env.getRequiredProperty("kac.read-timeout", Duration.class)),
                app.getBean(InterfaceLogService.class), FAKE_KEY, env.getRequiredProperty("kac.airport-code"));
    }

    private LocalTime depTime(ConfigurableApplicationContext app) {
        return app.getBean(JdbcTemplate.class)
                .queryForObject("SELECT dep_time FROM FLIGHT WHERE ops_flight_no = 'KE1013'", Timestamp.class)
                .toLocalDateTime().toLocalTime();
    }

    private Map<String, Object> interfaceLog(ConfigurableApplicationContext app) {
        return app.getBean(JdbcTemplate.class).queryForMap("SELECT * FROM INTERFACE_LOG");
    }
}
