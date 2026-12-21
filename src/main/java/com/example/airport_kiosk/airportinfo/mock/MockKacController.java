package com.example.airport_kiosk.airportinfo.mock;

import com.example.airport_kiosk.airportinfo.mock.MockKacResponse.Item;
import java.time.format.DateTimeFormatter;
import java.util.List;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

/**
 * 가상 공항공사 운항정보 API. 키오스크 코드는 이 클래스를 직접 부르지 않고 HTTP로만 호출한다.
 * 인증키 없이 실행하고, 언제 생길지 모르는 결항·지연을 설정값(mock.kac.status)으로 재현하려고 둔다
 */
@RestController
@RequestMapping("/mock-kac")
public class MockKacController {

    private static final String DEPARTURE = "O";
    private static final int DELAY_MINUTES = 30;
    private static final DateTimeFormatter HHMM = DateTimeFormatter.ofPattern("HHmm");

    private final MockKacMapper mockKacMapper;
    private final MockKacStatus status;
    // 공항공사 응답 지연(ms). 연계 타임아웃을 시험하려고 둔 값이며 기본값은 0(지연 없음)
    private final long delayMs;

    public MockKacController(
            MockKacMapper mockKacMapper,
            @Value("${mock.kac.status}") MockKacStatus status,
            @Value("${mock.kac.delay-ms}") long delayMs) {
        this.mockKacMapper = mockKacMapper;
        this.status = status;
        this.delayMs = delayMs;
    }

    // 실제 API와 같은 파라미터로 받는다. serviceKey와 type은 받지 않고 무시한다 (키 검사 없음, 응답은 항상 JSON)
    // 가상 항공편은 모두 김포 출발이라 공항과 출발·도착의 기본값을 GMP, O로 둔다
    @GetMapping("/info")
    public MockKacResponse findFlights(
            @RequestParam("schFln") String opsFlightNo,
            @RequestParam(name = "schAirCode", defaultValue = "GMP") String airport,
            @RequestParam(name = "schIOType", defaultValue = DEPARTURE) String ioType) {
        delay();
        if (!DEPARTURE.equals(ioType)) {
            return MockKacResponse.of(List.of());
        }
        List<Item> items = mockKacMapper.findDepartures(opsFlightNo, airport).stream()
                .map(this::toItem)
                .toList();
        return MockKacResponse.of(items);
    }

    private Item toItem(MockKacFlight flight) {
        String std = flight.getDepTime().format(HHMM);
        // 변경 시각은 DELAYED일 때만 있다. 실제 응답의 출발 전 편은 지연이어도 etd가 null이다 (DELAYED_NO_TIME)
        String etd = status == MockKacStatus.DELAYED
                ? flight.getDepTime().plusMinutes(DELAY_MINUTES).format(HHMM) : null;
        return new Item(flight.getOpsFlightNo(), std, etd, DEPARTURE, "국내",
                status.getRmkKor(), status.getRmkEng(), flight.getArrAirport(), flight.getDepAirport());
    }

    // 응답을 보내기 전에만 설정한 시간만큼 기다린다
    private void delay() {
        if (delayMs <= 0) {
            return;
        }
        try {
            Thread.sleep(delayMs);
        } catch (InterruptedException e) {
            // 서버가 종료되며 스레드를 멈추면 기다리기를 그만두고, 멈춤 요청 표시는 되살려 둔다
            Thread.currentThread().interrupt();
        }
    }
}
