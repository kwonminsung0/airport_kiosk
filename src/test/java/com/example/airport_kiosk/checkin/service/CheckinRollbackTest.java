package com.example.airport_kiosk.checkin.service;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.doThrow;

import com.example.airport_kiosk.airline.client.AirlineReservation;
import com.example.airport_kiosk.checkin.mapper.BoardingPassMapper;
import java.time.Clock;
import java.time.LocalDateTime;
import java.util.Map;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.test.context.ActiveProfiles;
import org.springframework.test.context.bean.override.mockito.MockitoBean;

// 탑승권 저장만 가짜로 바꿔 실패시킨다. 롤백 결과를 보려면 실제로 커밋·롤백되어야 하므로 @Transactional을 붙이지 않는다
@SpringBootTest
@ActiveProfiles("test")
class CheckinRollbackTest {

    private static final String PNR = "DEF456";

    @Autowired
    private CheckinCompletionService checkinCompletionService;

    @Autowired
    private JdbcTemplate jdbcTemplate;

    // 서비스와 같은 Clock(Asia/Seoul)으로 출발 시각을 만든다
    @Autowired
    private Clock clock;

    @MockitoBean
    private BoardingPassMapper boardingPassMapper;

    @AfterEach
    void cleanUp() {
        TestCheckinCleaner.clean(jdbcTemplate, PNR);
    }

    @Test
    @DisplayName("탑승권 생성 단계에서 예외가 나면 좌석 배정과 체크인 기록이 함께 롤백된다")
    void rollsBackSeatAndCheckinWhenBoardingPassFails() {
        Long flightId = jdbcTemplate.queryForObject("SELECT flight_id FROM FLIGHT WHERE flight_no = 'ZZ101'", Long.class);
        Long seatId = jdbcTemplate.queryForObject(
                "SELECT seat_id FROM SEAT WHERE flight_id = ? AND seat_no = '7D'", Long.class, flightId);
        AirlineReservation reservation = new AirlineReservation(PNR, "LEE", "JIYOUNG", 23, flightId,
                "ZZ101", "GMP", "CJU", LocalDateTime.now(clock).plusHours(5), "12");
        doThrow(new IllegalStateException("탑승권 저장 실패(테스트)")).when(boardingPassMapper).insert(any());

        assertThatThrownBy(() -> checkinCompletionService.complete(reservation, seatId))
                .isInstanceOf(IllegalStateException.class);

        Map<String, Object> seat = jdbcTemplate.queryForMap("SELECT status, pnr FROM SEAT WHERE seat_id = ?", seatId);
        assertThat(seat.get("STATUS")).isEqualTo("AVAILABLE");
        assertThat(seat.get("PNR")).isNull();
        assertThat(jdbcTemplate.queryForObject("SELECT COUNT(*) FROM CHECKIN WHERE pnr = ?", Integer.class, PNR))
                .isZero();
    }
}
