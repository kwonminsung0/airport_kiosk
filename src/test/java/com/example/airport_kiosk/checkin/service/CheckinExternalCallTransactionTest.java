package com.example.airport_kiosk.checkin.service;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyLong;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.Mockito.doAnswer;
import static org.mockito.Mockito.when;

import com.example.airport_kiosk.airline.client.AirlineClient;
import com.example.airport_kiosk.airline.client.AirlineReservation;
import com.example.airport_kiosk.airportinfo.client.KacFlightClient;
import com.example.airport_kiosk.airportinfo.dto.FlightStatus;
import com.example.airport_kiosk.airportinfo.dto.FlightStatusResponse;
import java.time.Clock;
import java.time.LocalDateTime;
import java.util.ArrayList;
import java.util.List;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.test.context.ActiveProfiles;
import org.springframework.test.context.bean.override.mockito.MockitoBean;
import org.springframework.test.context.bean.override.mockito.MockitoSpyBean;
import org.springframework.transaction.support.TransactionSynchronizationManager;

/**
 * 외부 시스템(항공사·공항공사)의 응답을 기다리는 동안 DB 트랜잭션(연결)을 잡고 있지 않은지 확인한다.
 * 외부 호출과 좌석 배정이 일어나는 순간에 트랜잭션이 열려 있었는지 기록해 비교한다.
 * 실제로 커밋되어야 하므로 테스트에 @Transactional을 붙이지 않고 끝난 뒤 지운다
 */
@SpringBootTest
@ActiveProfiles("test")
class CheckinExternalCallTransactionTest {

    // 시연 데이터에 없는 예약번호 (CHECKIN은 예약 테이블을 참조하지 않는다)
    private static final String PNR = "QQQ222";

    @Autowired
    private CheckinService checkinService;

    @Autowired
    private JdbcTemplate jdbcTemplate;

    // 서비스와 같은 Clock(Asia/Seoul)으로 출발 시각을 만든다
    @Autowired
    private Clock clock;

    @MockitoBean
    private AirlineClient airlineClient;

    @MockitoBean
    private KacFlightClient kacFlightClient;

    @MockitoSpyBean
    private SeatService seatService;

    @AfterEach
    void cleanUp() {
        TestCheckinCleaner.clean(jdbcTemplate, PNR);
    }

    @Test
    @DisplayName("체크인 확정 때 항공사·공항공사 호출은 트랜잭션 밖에서, 좌석 배정은 트랜잭션 안에서 일어난다")
    void callsExternalSystemsOutsideTransaction() {
        Long flightId = jdbcTemplate.queryForObject("SELECT flight_id FROM FLIGHT WHERE flight_no = 'ZZ101'", Long.class);
        Long seatId = jdbcTemplate.queryForObject(
                "SELECT seat_id FROM SEAT WHERE flight_id = ? AND seat_no = '9E'", Long.class, flightId);
        List<String> events = new ArrayList<>();
        when(airlineClient.findReservation(PNR, "KIM")).thenAnswer(invocation -> {
            events.add("항공사 호출: 트랜잭션=" + TransactionSynchronizationManager.isActualTransactionActive());
            return new AirlineReservation(PNR, "KIM", "MINSU", 23, flightId, "ZZ101", "GMP", "CJU",
                    LocalDateTime.now(clock).plusHours(5), "12");
        });
        when(kacFlightClient.findFlightStatus(anyString())).thenAnswer(invocation -> {
            events.add("공항공사 호출: 트랜잭션=" + TransactionSynchronizationManager.isActualTransactionActive());
            return new FlightStatusResponse(FlightStatus.NORMAL, null);
        });
        // 대조군: 기록 방법이 맞다면 트랜잭션 안의 좌석 배정은 true로 기록되어야 한다
        doAnswer(invocation -> {
            events.add("좌석 배정: 트랜잭션=" + TransactionSynchronizationManager.isActualTransactionActive());
            return invocation.callRealMethod();
        }).when(seatService).assignSeat(anyLong(), anyLong(), any());

        checkinService.checkin(PNR, "KIM", seatId);

        assertThat(events).containsExactly(
                "항공사 호출: 트랜잭션=false",
                "공항공사 호출: 트랜잭션=false",
                "좌석 배정: 트랜잭션=true");
    }
}
