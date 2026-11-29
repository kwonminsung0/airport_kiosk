package com.example.airport_kiosk.checkin;

import static org.assertj.core.api.Assertions.assertThat;

import com.example.airport_kiosk.airline.client.AirlineReservation;
import com.example.airport_kiosk.checkin.service.CheckinCompletionService;
import com.example.airport_kiosk.common.exception.BusinessException;
import java.sql.Timestamp;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.Future;
import java.util.concurrent.TimeUnit;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.jdbc.core.ConnectionCallback;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.test.context.ActiveProfiles;

// 스레드마다 트랜잭션이 따로 커밋되어야 하므로 테스트에 @Transactional을 붙이지 않는다. 대신 끝나면 데이터를 되돌린다
@SpringBootTest
@ActiveProfiles("test")
class CheckinConcurrencyTest {

    private static final Logger log = LoggerFactory.getLogger(CheckinConcurrencyTest.class);
    private static final String PNR = "GHI789";
    // 시연 데이터의 배정 좌석(2B·2C·6E)과 다른 테스트가 쓰는 좌석을 피한 빈 좌석 10개
    private static final List<String> SEAT_NOS =
            List.of("9A", "9B", "9C", "9D", "9E", "9F", "10A", "10B", "10C", "10D");

    @Autowired
    private CheckinCompletionService checkinCompletionService;

    @Autowired
    private JdbcTemplate jdbcTemplate;

    @AfterEach
    void cleanUp() {
        jdbcTemplate.update(
                "DELETE FROM BOARDING_PASS WHERE checkin_id IN (SELECT checkin_id FROM CHECKIN WHERE pnr = ?)", PNR);
        jdbcTemplate.update("DELETE FROM CHECKIN WHERE pnr = ?", PNR);
        jdbcTemplate.update("UPDATE SEAT SET status = 'AVAILABLE', pnr = NULL WHERE pnr = ?", PNR);
    }

    @Test
    @DisplayName("같은 예약으로 다른 좌석 10개에 동시에 체크인하면 한 번만 성공하고 나머지 9번은 409 ALREADY_CHECKED_IN이며 좌석은 하나만 배정된다")
    void onlyOneCheckinWinsForSamePnr() throws Exception {
        Map<String, Object> flight = jdbcTemplate.queryForMap(
                "SELECT flight_id, dep_time FROM FLIGHT WHERE flight_no = 'ZZ101'");
        Long flightId = ((Number) flight.get("FLIGHT_ID")).longValue();
        AirlineReservation reservation = new AirlineReservation(PNR, "PARK", "JUNHO", 15, flightId, "ZZ101",
                "ICN", "NRT", ((Timestamp) flight.get("DEP_TIME")).toLocalDateTime(), "12");

        ExecutorService executor = Executors.newFixedThreadPool(SEAT_NOS.size());
        List<String> outcomes = new ArrayList<>();
        try {
            CountDownLatch ready = new CountDownLatch(SEAT_NOS.size());
            CountDownLatch start = new CountDownLatch(1);
            List<Future<String>> results = new ArrayList<>();
            for (String seatNo : SEAT_NOS) {
                Long seatId = jdbcTemplate.queryForObject(
                        "SELECT seat_id FROM SEAT WHERE flight_id = ? AND seat_no = ?", Long.class, flightId, seatNo);
                results.add(executor.submit(() -> {
                    ready.countDown();
                    start.await(); // 모든 스레드가 준비된 뒤 한꺼번에 출발한다
                    try {
                        checkinCompletionService.complete(reservation, seatId);
                        return "SUCCESS " + seatNo;
                    } catch (BusinessException e) {
                        return e.getErrorCode().name();
                    }
                }));
            }
            assertThat(ready.await(10, TimeUnit.SECONDS)).isTrue();
            start.countDown();
            for (Future<String> result : results) {
                // BusinessException이 아닌 예외(UNIQUE 위반 그대로, 잠금 시간 초과 등)는 여기서 드러나 테스트가 실패한다
                outcomes.add(result.get(30, TimeUnit.SECONDS));
            }
        } finally {
            executor.shutdown();
        }

        List<String> winners = outcomes.stream().filter(outcome -> outcome.startsWith("SUCCESS")).toList();
        long alreadyCheckedIn = outcomes.stream().filter("ALREADY_CHECKED_IN"::equals).count();
        List<String> assignedSeats = jdbcTemplate.queryForList(
                "SELECT seat_no FROM SEAT WHERE pnr = ?", String.class, PNR);
        log.info("동시 체크인 결과: DB={}, 성공={}, ALREADY_CHECKED_IN={}건, 배정 좌석={}",
                jdbcTemplate.execute((ConnectionCallback<String>) c -> c.getMetaData().getDatabaseProductName()),
                winners, alreadyCheckedIn, assignedSeats);

        assertThat(winners).hasSize(1);
        assertThat(alreadyCheckedIn).isEqualTo(SEAT_NOS.size() - 1);
        // 실패한 9번의 좌석 배정은 모두 롤백되어, 성공한 좌석 하나만 남는다
        assertThat(assignedSeats).hasSize(1);
        assertThat(winners.get(0)).isEqualTo("SUCCESS " + assignedSeats.get(0));
        assertThat(jdbcTemplate.queryForObject("SELECT COUNT(*) FROM CHECKIN WHERE pnr = ?", Integer.class, PNR))
                .isEqualTo(1);
    }
}
