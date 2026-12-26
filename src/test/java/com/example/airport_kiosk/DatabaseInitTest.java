package com.example.airport_kiosk;

import static org.assertj.core.api.Assertions.assertThat;

import java.sql.Connection;
import java.sql.SQLException;
import java.sql.Timestamp;
import java.time.Duration;
import java.util.List;
import java.util.Map;
import javax.sql.DataSource;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.condition.DisabledIfEnvironmentVariable;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.test.context.ActiveProfiles;

@SpringBootTest
@ActiveProfiles("test")
class DatabaseInitTest {

    @Autowired
    private DataSource dataSource;

    @Autowired
    private JdbcTemplate jdbcTemplate;

    // 시드의 탑승 시각이 발급 규칙(설정값)과 어긋나면 실패하도록 숫자를 직접 쓰지 않고 설정을 읽는다
    @Value("${checkin.boarding-before}")
    private Duration boardingBefore;

    // 환경 변수로 Oracle 주소를 줘서 실제 Oracle에서 전체 테스트를 돌릴 때만 건너뛴다.
    // 연결된 DB가 아니라 환경 변수를 보므로, 테스트 설정이 잘못되어 H2가 아닌 DB에 연결되면 건너뛰지 않고 실패한다
    @Test
    @DisabledIfEnvironmentVariable(named = "SPRING_DATASOURCE_URL", matches = "jdbc:oracle:.*",
            disabledReason = "실제 Oracle에서 실행 중이라 H2 확인은 건너뛴다")
    @DisplayName("테스트는 Oracle 모드의 H2에 연결된다")
    void connectsToH2InOracleMode() throws SQLException {
        try (Connection connection = dataSource.getConnection()) {
            assertThat(connection.getMetaData().getDatabaseProductName()).isEqualTo("H2");
        }
        String mode = jdbcTemplate.queryForObject(
                "SELECT SETTING_VALUE FROM INFORMATION_SCHEMA.SETTINGS WHERE SETTING_NAME = 'MODE'", String.class);
        assertThat(mode).isEqualTo("Oracle");
    }

    @Test
    @DisplayName("schema.sql과 data.sql이 실행되어 항공편 3건, 예약 8건, 좌석 180개, 체크인 3건, 탑승권 3건이 들어간다")
    void loadsInitialData() {
        assertThat(count("FLIGHT")).isEqualTo(3);
        assertThat(count("AL_RESERVATION")).isEqualTo(8);
        assertThat(count("SEAT")).isEqualTo(180);
        assertThat(count("CHECKIN")).isEqualTo(3);
        assertThat(count("BOARDING_PASS")).isEqualTo(3);
    }

    @Test
    @DisplayName("항공편마다 좌석이 10행 x 6열(1A~10F) 60개이고, 좌석 수가 항공편의 행 x 열과 같다")
    void createsSeatsFromFlightRowsAndCols() {
        List<Map<String, Object>> flights = jdbcTemplate.queryForList("""
                SELECT f.flight_no, f.seat_rows, f.seat_cols, COUNT(s.seat_id) AS seat_count,
                       MIN(s.seat_no) AS min_seat_no, MAX(s.seat_no) AS max_seat_no
                FROM FLIGHT f LEFT JOIN SEAT s ON s.flight_id = f.flight_id
                GROUP BY f.flight_no, f.seat_rows, f.seat_cols
                """);

        assertThat(flights).hasSize(3).allSatisfy(flight -> {
            assertThat(((Number) flight.get("SEAT_ROWS")).intValue()).isEqualTo(10);
            assertThat(((Number) flight.get("SEAT_COLS")).intValue()).isEqualTo(6);
            assertThat(((Number) flight.get("SEAT_COUNT")).intValue()).isEqualTo(60);
            // 문자열 순서라 MIN은 10A, MAX는 9F
            assertThat(flight.get("MIN_SEAT_NO")).isEqualTo("10A");
            assertThat(flight.get("MAX_SEAT_NO")).isEqualTo("9F");
        });
    }

    @Test
    @DisplayName("키오스크는 김포공항 설치로 가정하므로 모든 항공편이 김포→제주이고, 운항 편명은 ZZ101에만 있다")
    void seedsGimpoFlightsWithOpsFlightNo() {
        List<Map<String, Object>> flights = jdbcTemplate.queryForList("""
                SELECT flight_no, dep_airport, arr_airport, ops_flight_no
                FROM FLIGHT
                ORDER BY flight_no
                """);

        // ZZ102·ZZ103은 체크인 시간 밖 확인용이라 운항 상태를 조회하지 않는다 (NULL이면 호출하지 않고 UNKNOWN)
        assertThat(flights).extracting(flight -> flight.get("FLIGHT_NO") + " " + flight.get("DEP_AIRPORT")
                        + " " + flight.get("ARR_AIRPORT") + " " + flight.get("OPS_FLIGHT_NO"))
                .containsExactly(
                        "ZZ101 GMP CJU KE1013",
                        "ZZ102 GMP CJU null",
                        "ZZ103 GMP CJU null");
    }

    @Test
    @DisplayName("시연용 체크인 승객 3명은 좌석이 배정되어 있고, 체크인 기록의 좌석과 같다")
    void seedsCheckedInPassengers() {
        List<Map<String, Object>> rows = jdbcTemplate.queryForList("""
                SELECT c.pnr, s.seat_no, s.status, s.pnr AS seat_pnr, f.flight_no
                FROM CHECKIN c
                JOIN SEAT s ON s.seat_id = c.seat_id
                JOIN FLIGHT f ON f.flight_id = c.flight_id AND f.flight_id = s.flight_id
                JOIN AL_RESERVATION r ON r.pnr = c.pnr AND r.flight_id = c.flight_id
                ORDER BY c.pnr
                """);

        assertThat(rows).extracting(row -> row.get("PNR") + " " + row.get("SEAT_NO") + " " + row.get("STATUS")
                        + " " + row.get("SEAT_PNR") + " " + row.get("FLIGHT_NO"))
                .containsExactly(
                        "STU111 2B ASSIGNED STU111 ZZ101",
                        "VWX222 2C ASSIGNED VWX222 ZZ101",
                        "YZA333 6E ASSIGNED YZA333 ZZ101");
        assertThat(jdbcTemplate.queryForObject("SELECT COUNT(*) FROM SEAT WHERE status = 'ASSIGNED'", Integer.class))
                .isEqualTo(3);
    }

    @Test
    @DisplayName("시연용 체크인 승객 3명은 탑승권이 있고, 번호 형식·게이트·탑승 시각(checkin.boarding-before)이 발급 규칙과 같다")
    void seedsBoardingPassesForCheckedInPassengers() {
        List<Map<String, Object>> rows = jdbcTemplate.queryForList("""
                SELECT c.pnr, bp.boarding_pass_no, bp.gate, f.gate AS flight_gate,
                       bp.boarding_time, f.dep_time, bp.issued_at, c.checked_in_at
                FROM BOARDING_PASS bp
                JOIN CHECKIN c ON c.checkin_id = bp.checkin_id
                JOIN FLIGHT f ON f.flight_id = c.flight_id
                ORDER BY c.pnr
                """);

        assertThat(rows).extracting(row -> row.get("PNR")).containsExactly("STU111", "VWX222", "YZA333");
        assertThat(rows).allSatisfy(row -> {
            // 체크인 때 발급하는 번호와 같은 형식 (헷갈리는 0·O·1·I를 뺀 대문자·숫자 10자)
            assertThat((String) row.get("BOARDING_PASS_NO")).matches("[2-9A-HJ-NP-Z]{10}");
            assertThat(row.get("GATE")).isEqualTo(row.get("FLIGHT_GATE"));
            assertThat(((Timestamp) row.get("BOARDING_TIME")).toLocalDateTime())
                    .isEqualTo(((Timestamp) row.get("DEP_TIME")).toLocalDateTime().minus(boardingBefore));
            assertThat(row.get("ISSUED_AT")).isEqualTo(row.get("CHECKED_IN_AT"));
        });
    }

    private int count(String table) {
        return jdbcTemplate.queryForObject("SELECT COUNT(*) FROM " + table, Integer.class);
    }
}
