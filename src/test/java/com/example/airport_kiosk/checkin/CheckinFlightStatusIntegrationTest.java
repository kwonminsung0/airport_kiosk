package com.example.airport_kiosk.checkin;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.Mockito.when;

import com.example.airport_kiosk.airline.client.AirlineClient;
import com.example.airport_kiosk.airline.client.AirlineReservation;
import com.example.airport_kiosk.airportinfo.dto.FlightStatus;
import com.example.airport_kiosk.checkin.dto.BoardingPassResponse;
import com.example.airport_kiosk.checkin.dto.ReservationLookupResponse;
import com.example.airport_kiosk.checkin.service.CheckinService;
import java.time.Clock;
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
 * 실제 KacFlightClient와 FLIGHT 테이블로 예약 조회·체크인 확정을 실행한다 (항공사만 가짜).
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

    // 서비스와 같은 Clock(Asia/Seoul)으로 출발 시각을 만든다. 실행 환경의 시간대가 달라도 체크인 가능 시간이 어긋나지 않는다
    @Autowired
    private Clock clock;

    @MockitoBean
    private AirlineClient airlineClient;

    private Long flightId;

    @BeforeEach
    void setUp() {
        flightId = jdbcTemplate.queryForObject("SELECT flight_id FROM FLIGHT WHERE flight_no = 'ZZ101'", Long.class);
        when(airlineClient.findReservation(PNR, "KIM")).thenReturn(new AirlineReservation(
                PNR, "KIM", "MINSU", 23, flightId, "ZZ101", "GMP", "CJU", LocalDateTime.now(clock).plusHours(5), "12"));
        jdbcTemplate.update("DELETE FROM INTERFACE_LOG");
    }

    // 다른 테스트가 시연 데이터를 그대로 쓰도록 운항 편명과 체크인 결과를 되돌린다
    @AfterEach
    void restore() {
        jdbcTemplate.update(
                "DELETE FROM BOARDING_PASS WHERE checkin_id IN (SELECT checkin_id FROM CHECKIN WHERE pnr = ?)", PNR);
        jdbcTemplate.update("DELETE FROM CHECKIN WHERE pnr = ?", PNR);
        jdbcTemplate.update("UPDATE SEAT SET status = 'AVAILABLE', pnr = NULL WHERE pnr = ?", PNR);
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
    @DisplayName("공항공사 연결에 실패해도 체크인 확정은 성공하고 탑승권 응답의 운항 상태는 UNKNOWN이다")
    void checksInWhenKacFails() {
        Long seatId = jdbcTemplate.queryForObject(
                "SELECT seat_id FROM SEAT WHERE flight_id = ? AND seat_no = '9F'", Long.class, flightId);

        BoardingPassResponse response = checkinService.checkin(PNR, "KIM", seatId);

        assertThat(response.getSeatNo()).isEqualTo("9F");
        assertThat(response.getFlightStatus().getStatus()).isEqualTo(FlightStatus.UNKNOWN);
        assertThat(jdbcTemplate.queryForObject("SELECT COUNT(*) FROM CHECKIN WHERE pnr = ?", Integer.class, PNR))
                .isEqualTo(1);
        assertThat(jdbcTemplate.queryForObject(
                "SELECT success_yn FROM INTERFACE_LOG WHERE interface_name = 'KAC_FLIGHT_STATUS'", String.class))
                .isEqualTo("N");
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

    // 연결에 실패해도 UNKNOWN이 되므로 상태만으로는 부르지 않았는지 알 수 없다. 연계 로그가 없는 것까지 확인한다
    @Test
    @DisplayName("운항 편명이 없는 항공편(ZZ102)이면 공항공사를 부르지 않고 UNKNOWN으로 체크인 확정에 성공한다 (연계 로그 없음)")
    void checksInWithoutKacWhenOpsFlightNoMissing() {
        Long zz102 = jdbcTemplate.queryForObject(
                "SELECT flight_id FROM FLIGHT WHERE flight_no = 'ZZ102' AND ops_flight_no IS NULL", Long.class);
        Long seatId = jdbcTemplate.queryForObject(
                "SELECT seat_id FROM SEAT WHERE flight_id = ? AND seat_no = '9F'", Long.class, zz102);
        // 시연 데이터의 ZZ102는 체크인이 마감된 항공편이라, 항공사 응답의 출발 시각만 체크인 가능 시간으로 준다
        when(airlineClient.findReservation(PNR, "KIM")).thenReturn(new AirlineReservation(
                PNR, "KIM", "MINSU", 23, zz102, "ZZ102", "GMP", "CJU", LocalDateTime.now(clock).plusHours(5), "15"));

        BoardingPassResponse response = checkinService.checkin(PNR, "KIM", seatId);

        assertThat(response.getFlightNo()).isEqualTo("ZZ102");
        assertThat(response.getSeatNo()).isEqualTo("9F");
        assertThat(response.getFlightStatus().getStatus()).isEqualTo(FlightStatus.UNKNOWN);
        assertThat(response.getFlightStatus().getChangedTime()).isNull();
        assertThat(jdbcTemplate.queryForObject("SELECT COUNT(*) FROM CHECKIN WHERE pnr = ?", Integer.class, PNR))
                .isEqualTo(1);
        List<Map<String, Object>> logs = jdbcTemplate.queryForList(
                "SELECT * FROM INTERFACE_LOG WHERE interface_name = 'KAC_FLIGHT_STATUS'");
        assertThat(logs).isEmpty();
    }
}
