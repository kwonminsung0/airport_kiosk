package com.example.airport_kiosk.checkin.service;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import com.example.airport_kiosk.airline.client.AirlineReservation;
import com.example.airport_kiosk.common.exception.BusinessException;
import com.example.airport_kiosk.common.exception.ErrorCode;
import java.sql.Timestamp;
import java.time.LocalDateTime;
import java.util.Map;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.test.context.ActiveProfiles;

// 실제 커밋·롤백 결과를 확인해야 하므로 테스트에 @Transactional을 붙이지 않는다. 대신 끝나면 데이터를 되돌린다
@SpringBootTest
@ActiveProfiles("test")
class CheckinCompletionServiceImplTest {

    private static final String PNR = "ABC123";

    @Autowired
    private CheckinCompletionService checkinCompletionService;

    @Autowired
    private JdbcTemplate jdbcTemplate;

    private Long flightId;
    private LocalDateTime depTime;
    private AirlineReservation reservation;

    @BeforeEach
    void setUp() {
        Map<String, Object> flight = jdbcTemplate.queryForMap(
                "SELECT flight_id, dep_time FROM FLIGHT WHERE flight_no = 'ZZ101'");
        flightId = ((Number) flight.get("FLIGHT_ID")).longValue();
        depTime = ((Timestamp) flight.get("DEP_TIME")).toLocalDateTime();
        reservation = new AirlineReservation(PNR, "KIM", "MINSU", 23, flightId, "ZZ101", "ICN", "NRT", depTime, "12");
    }

    @AfterEach
    void cleanUp() {
        TestCheckinCleaner.clean(jdbcTemplate, PNR);
    }

    @Test
    @DisplayName("체크인하면 좌석 배정·체크인 기록·탑승권이 함께 저장되고 탑승권 번호를 돌려준다")
    void completesCheckin() {
        Long seatId = seatId("7A");

        String boardingPassNo = checkinCompletionService.complete(reservation, seatId);

        // 헷갈리는 0·O·1·I를 뺀 대문자·숫자 10자
        assertThat(boardingPassNo).matches("[2-9A-HJ-NP-Z]{10}");
        Map<String, Object> seat = jdbcTemplate.queryForMap("SELECT status, pnr FROM SEAT WHERE seat_id = ?", seatId);
        assertThat(seat.get("STATUS")).isEqualTo("ASSIGNED");
        assertThat(seat.get("PNR")).isEqualTo(PNR);
        Map<String, Object> pass = jdbcTemplate.queryForMap("""
                SELECT c.seat_id, c.last_name, bp.gate, bp.boarding_time
                FROM BOARDING_PASS bp JOIN CHECKIN c ON c.checkin_id = bp.checkin_id
                WHERE bp.boarding_pass_no = ?
                """, boardingPassNo);
        assertThat(((Number) pass.get("SEAT_ID")).longValue()).isEqualTo(seatId);
        assertThat(pass.get("LAST_NAME")).isEqualTo("KIM");
        assertThat(pass.get("GATE")).isEqualTo("12");
        // 탑승 시각 = 출발 30분 전 (checkin.boarding-before)
        assertThat(((Timestamp) pass.get("BOARDING_TIME")).toLocalDateTime()).isEqualTo(depTime.minusMinutes(30));
    }

    @Test
    @DisplayName("같은 예약으로 다른 좌석에 두 번 체크인하면 409 ALREADY_CHECKED_IN이고 두 번째 좌석은 AVAILABLE로 롤백된다")
    void rejectsSecondCheckinAndRollsBackSeat() {
        checkinCompletionService.complete(reservation, seatId("7A"));
        Long secondSeatId = seatId("7B");

        assertThatThrownBy(() -> checkinCompletionService.complete(reservation, secondSeatId))
                .isInstanceOf(BusinessException.class)
                .extracting("errorCode").isEqualTo(ErrorCode.ALREADY_CHECKED_IN);

        Map<String, Object> seat = jdbcTemplate.queryForMap(
                "SELECT status, pnr FROM SEAT WHERE seat_id = ?", secondSeatId);
        assertThat(seat.get("STATUS")).isEqualTo("AVAILABLE");
        assertThat(seat.get("PNR")).isNull();
        assertThat(count("SELECT COUNT(*) FROM CHECKIN WHERE pnr = ?")).isEqualTo(1);
        assertThat(count("SELECT COUNT(*) FROM SEAT WHERE pnr = ?")).isEqualTo(1);
    }

    @Test
    @DisplayName("이미 배정된 좌석이면 409 SEAT_ALREADY_TAKEN이고 체크인 기록과 탑승권을 만들지 않는다")
    void rejectsTakenSeat() {
        // 시연 데이터에서 STU111이 배정받은 좌석
        Long takenSeatId = seatId("2B");

        assertThatThrownBy(() -> checkinCompletionService.complete(reservation, takenSeatId))
                .isInstanceOf(BusinessException.class)
                .extracting("errorCode").isEqualTo(ErrorCode.SEAT_ALREADY_TAKEN);

        assertThat(count("SELECT COUNT(*) FROM CHECKIN WHERE pnr = ?")).isZero();
    }

    @Test
    @DisplayName("예약한 항공편에 없는 좌석이면 404 SEAT_NOT_FOUND이고 체크인 기록을 만들지 않는다")
    void rejectsSeatOfOtherFlight() {
        Long otherFlightSeatId = jdbcTemplate.queryForObject("""
                SELECT s.seat_id FROM SEAT s JOIN FLIGHT f ON f.flight_id = s.flight_id
                WHERE f.flight_no = 'ZZ102' AND s.seat_no = '7A'
                """, Long.class);

        assertThatThrownBy(() -> checkinCompletionService.complete(reservation, otherFlightSeatId))
                .isInstanceOf(BusinessException.class)
                .extracting("errorCode").isEqualTo(ErrorCode.SEAT_NOT_FOUND);

        assertThat(count("SELECT COUNT(*) FROM CHECKIN WHERE pnr = ?")).isZero();
    }

    private Long seatId(String seatNo) {
        return jdbcTemplate.queryForObject(
                "SELECT seat_id FROM SEAT WHERE flight_id = ? AND seat_no = ?", Long.class, flightId, seatNo);
    }

    private int count(String sql) {
        return jdbcTemplate.queryForObject(sql, Integer.class, PNR);
    }
}
