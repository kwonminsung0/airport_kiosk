package com.example.airport_kiosk.airportinfo.mock;

import java.time.LocalDateTime;
import lombok.Getter;
import lombok.NoArgsConstructor;

/** 가상 공항공사 API가 응답을 만들 때 쓰는 항공편 (FLIGHT 조회 결과) */
@Getter
@NoArgsConstructor
public class MockKacFlight {

    private String opsFlightNo;
    private String depAirport;
    private String arrAirport;
    private LocalDateTime depTime;
}
