package com.example.airport_kiosk.bagdrop;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.Mockito.times;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import com.example.airport_kiosk.airline.client.AirlineClient;
import com.example.airport_kiosk.airline.client.AirlineReservation;
import com.example.airport_kiosk.bagdrop.service.BagdropService;
import com.example.airport_kiosk.common.exception.BusinessException;
import com.zaxxer.hikari.HikariDataSource;
import java.math.BigDecimal;
import java.time.LocalDateTime;
import java.util.ArrayList;
import java.util.List;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.Future;
import java.util.concurrent.TimeUnit;
import javax.sql.DataSource;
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
import org.springframework.test.context.bean.override.mockito.MockitoBean;

// 스레드마다 저장이 따로 커밋되어야 하므로 테스트에 @Transactional을 붙이지 않는다. 대신 끝나면 데이터를 되돌린다
@SpringBootTest
@ActiveProfiles("test")
class BaggageConcurrencyTest {

    private static final Logger log = LoggerFactory.getLogger(BaggageConcurrencyTest.class);
    // data.sql의 시연 탑승권 (VWX222, 수하물 없음). 다른 테스트가 쓰는 STU111의 탑승권과 겹치지 않게 한다
    private static final String PASS_NO = "M4TZ8RD6NE";
    // 등록은 트랜잭션 없이 문장마다 커넥션을 빌렸다 돌려준다. 스레드 수를 커넥션 풀 크기 이하로 두어
    // 커넥션을 기다리느라 늦게 출발하는 스레드가 없게 한다 (아래에서 풀 크기와 비교한다)
    private static final int THREADS = 10;

    @Autowired
    private BagdropService bagdropService;

    @Autowired
    private JdbcTemplate jdbcTemplate;

    @Autowired
    private DataSource dataSource;

    // 항공사는 가짜로 바꾼다. 실제 항공사 호출처럼 시간이 걸리는 자리에서 10개 스레드가 모두 모일 때까지 기다리게 해,
    // 모두가 '이미 등록했는지' 확인을 통과한 뒤 저장으로 가게 만든다 (UNIQUE 제약이 막는 경로를 반드시 지나게 한다)
    @MockitoBean
    private AirlineClient airlineClient;

    @AfterEach
    void cleanUp() {
        jdbcTemplate.update("DELETE FROM BAGGAGE WHERE boarding_pass_no = ?", PASS_NO);
    }

    @Test
    @DisplayName("같은 탑승권으로 수하물 10개를 동시에 등록하면 한 번만 성공하고 나머지 9번은 409 BAGGAGE_ALREADY_REGISTERED이며 수하물은 1행만 남는다")
    void onlyOneBaggageWinsForSameBoardingPass() throws Exception {
        int poolSize = dataSource.unwrap(HikariDataSource.class).getMaximumPoolSize();
        assertThat(THREADS).isLessThanOrEqualTo(poolSize);

        CountDownLatch atAirline = new CountDownLatch(THREADS);
        when(airlineClient.findReservation(anyString(), anyString())).thenAnswer(invocation -> {
            atAirline.countDown();
            // 10초 안에 다 모이지 않으면 그냥 진행하지 않고 실패시킨다 (BusinessException이 아니라 Future.get에서 드러난다)
            if (!atAirline.await(10, TimeUnit.SECONDS)) {
                throw new IllegalStateException("10초 안에 모든 스레드가 항공사 호출 자리에 모이지 않았습니다");
            }
            return new AirlineReservation("VWX222", "KANG", "DOYUN", 23, 1L, "ZZ101", "ICN", "NRT",
                    LocalDateTime.of(2026, 11, 30, 18, 0), "12");
        });

        ExecutorService executor = Executors.newFixedThreadPool(THREADS);
        List<String> outcomes = new ArrayList<>();
        try {
            CountDownLatch ready = new CountDownLatch(THREADS);
            CountDownLatch start = new CountDownLatch(1);
            List<Future<String>> results = new ArrayList<>();
            for (int i = 0; i < THREADS; i++) {
                results.add(executor.submit(() -> {
                    ready.countDown();
                    start.await(); // 모든 스레드가 준비된 뒤 한꺼번에 출발한다
                    try {
                        return "SUCCESS " + bagdropService.registerBaggage(PASS_NO, new BigDecimal("20.0")).getTagNo();
                    } catch (BusinessException e) {
                        return e.getErrorCode().name();
                    }
                }));
            }
            assertThat(ready.await(10, TimeUnit.SECONDS)).isTrue();
            start.countDown();
            for (Future<String> result : results) {
                // BusinessException이 아닌 예외(UNIQUE 위반 그대로 등)는 여기서 드러나 테스트가 실패한다
                outcomes.add(result.get(30, TimeUnit.SECONDS));
            }
        } finally {
            // 단언이 먼저 실패하면 남은 스레드가 start.await()에서 계속 기다린다.
            // shutdown()은 새 작업만 막고 기다리는 작업은 깨우지 않으므로, shutdownNow()로 interrupt해 끝낸다
            executor.shutdownNow();
        }

        List<String> winners = outcomes.stream().filter(outcome -> outcome.startsWith("SUCCESS")).toList();
        long alreadyRegistered = outcomes.stream().filter("BAGGAGE_ALREADY_REGISTERED"::equals).count();
        List<String> savedTags = jdbcTemplate.queryForList(
                "SELECT tag_no FROM BAGGAGE WHERE boarding_pass_no = ?", String.class, PASS_NO);
        log.info("동시 수하물 등록 결과: DB={}, 커넥션 풀={}, 성공={}, BAGGAGE_ALREADY_REGISTERED={}건, 저장된 태그={}",
                jdbcTemplate.execute((ConnectionCallback<String>) c -> c.getMetaData().getDatabaseProductName()),
                poolSize, winners, alreadyRegistered, savedTags);

        // 10개 스레드가 모두 항공사 호출까지 왔다 = 모두 '이미 등록' 확인을 통과했다. 9번은 UNIQUE가 막은 것이다
        verify(airlineClient, times(THREADS)).findReservation("VWX222", "KANG");
        assertThat(winners).hasSize(1);
        assertThat(alreadyRegistered).isEqualTo(THREADS - 1);
        assertThat(savedTags).hasSize(1);
        assertThat(winners.get(0)).isEqualTo("SUCCESS " + savedTags.get(0));
    }
}
