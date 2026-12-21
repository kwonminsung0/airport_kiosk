package com.example.airport_kiosk.airportinfo.mock;

import static org.assertj.core.api.Assertions.assertThat;

import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.test.context.ActiveProfiles;

// 컨트롤러 테스트는 Mapper가 가짜이고, 연결 테스트는 클라이언트가 편명을 한 번 더 걸러서 SQL의 조건은 여기서 확인한다
@SpringBootTest
@ActiveProfiles("test")
class MockKacMapperTest {

    @Autowired
    private MockKacMapper mockKacMapper;

    @Test
    @DisplayName("운항 편명과 출발 공항이 맞는 항공편만 찾는다")
    void findsDeparture() {
        assertThat(mockKacMapper.findDepartures("KE1013", "GMP")).singleElement().satisfies(flight -> {
            assertThat(flight.getOpsFlightNo()).isEqualTo("KE1013");
            assertThat(flight.getDepAirport()).isEqualTo("GMP");
            assertThat(flight.getArrAirport()).isEqualTo("CJU");
            assertThat(flight.getDepTime()).isNotNull();
        });
    }

    @Test
    @DisplayName("편명이 없거나 출발 공항이 다르면 찾지 않는다")
    void findsNothingWhenFlightNoOrAirportDiffers() {
        assertThat(mockKacMapper.findDepartures("KE9999", "GMP")).isEmpty();
        assertThat(mockKacMapper.findDepartures("KE1013", "CJU")).isEmpty();
    }
}
