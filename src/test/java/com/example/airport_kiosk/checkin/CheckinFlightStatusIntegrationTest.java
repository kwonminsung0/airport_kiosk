package com.example.airport_kiosk.checkin;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.Mockito.when;

import com.example.airport_kiosk.airline.client.AirlineClient;
import com.example.airport_kiosk.airline.client.AirlineReservation;
import com.example.airport_kiosk.airportinfo.dto.FlightStatus;
import com.example.airport_kiosk.checkin.dto.ReservationLookupResponse;
import com.example.airport_kiosk.checkin.service.CheckinService;
import java.time.LocalDateTime;
import java.util.List;
import java.util.Map;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.test.context.ActiveProfiles;
import org.springframework.test.context.bean.override.mockito.MockitoBean;

/**
 * 실제 KacFlightClient와 FLIGHT 테이블로 예약 조회를 실행한다 (항공사만 가짜).
 * 테스트 설정의 공항공사 주소(localhost:1)는 연결이 바로 거부되므로, 연계 실패 상황이 된다
 */
@SpringBootTest
@ActiveProfiles("test")
class CheckinFlightStatusIntegrationTest {

    // 시연 데이터에 없는 예약번호. 체크인 기록이 없어 "체크인 전" 예약이 된다
    private static final String PNR = "QQQ111";

    @Autowired
    private CheckinService checkinService;

    @Autowired
    private JdbcTemplate jdbcTemplate;

    @MockitoBean
    private AirlineClient airlineClient;

    private Long flightId;

    @BeforeEach
    void setUp() {
        flightId = jdbcTemplate.queryForObject("SELECT flight_id FROM FLIGHT WHERE flight_no = 'ZZ101'", Long.class);
        when(airlineClient.findReservation(PNR, "KIM")).thenReturn(new AirlineReservation(
                PNR, "KIM", "MINSU", 23, flightId, "ZZ101", "GMP", "CJU", LocalDateTime.now().plusHours(5), "12"));
        jdbcTemplate.update("DELETE FROM INTERFACE_LOG");
    }

    // 다른 테스트가 시연 데이터의 운항 편명을 그대로 쓰도록 되돌린다
    @AfterEach
    void restoreOpsFlightNo() {
        jdbcTemplate.update("UPDATE FLIGHT SET ops_flight_no = 'KE1013' WHERE flight_id = ?", flightId);
    }

    @Test
    @DisplayName("공항공사 연결에 실패해도 예약 조회는 성공하고 운항 상태는 UNKNOWN, 연계 로그는 실패(N)로 남는다")
    void continuesWhenKacFails() {
        ReservationLookupResponse response = checkinService.lookupReservation(PNR, "KIM");

        assertThat(response.isCheckedIn()).isFalse();
        assertThat(response.getFlightStatus().getStatus()).isEqualTo(FlightStatus.UNKNOWN);
        assertThat(response.getFlightStatus().getChangedTime()).isNull();
        Map<String, Object> log = jdbcTemplate.queryForMap(
                "SELECT * FROM INTERFACE_LOG WHERE interface_name = 'KAC_FLIGHT_STATUS'");
        assertThat(log.get("REQUEST_SUMMARY")).isEqualTo("opsFlightNo=KE1013");
        assertThat(log.get("SUCCESS_YN")).isEqualTo("N");
    }

    @Test
    @DisplayName("운항 편명이 없는 항공편이면 공항공사를 부르지 않고 UNKNOWN으로 조회에 성공한다 (연계 로그 없음)")
    void skipsKacWhenOpsFlightNoMissing() {
        jdbcTemplate.update("UPDATE FLIGHT SET ops_flight_no = NULL WHERE flight_id = ?", flightId);

        ReservationLookupResponse response = checkinService.lookupReservation(PNR, "KIM");

        assertThat(response.getFlightStatus().getStatus()).isEqualTo(FlightStatus.UNKNOWN);
        List<Map<String, Object>> logs = jdbcTemplate.queryForList(
                "SELECT * FROM INTERFACE_LOG WHERE interface_name = 'KAC_FLIGHT_STATUS'");
        assertThat(logs).isEmpty();
    }
}
