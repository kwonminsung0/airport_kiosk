package com.example.airport_kiosk.airportinfo.mock;

import static org.hamcrest.Matchers.hasEntry;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.content;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import java.nio.charset.StandardCharsets;
import java.time.LocalDateTime;
import java.util.List;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;
import org.springframework.core.io.ClassPathResource;
import org.springframework.test.json.JsonCompareMode;
import org.springframework.test.web.servlet.ResultActions;
import org.springframework.test.web.servlet.setup.MockMvcBuilders;

class MockKacControllerTest {

    private static final String ITEM = "$.response.body.items.item[0]";
    private final MockKacMapper mockKacMapper = mock(MockKacMapper.class);

    // "결항"·"CANCELLED"는 실제 응답에서 아직 확인하지 못한 가정한 값이다
    @ParameterizedTest(name = "{0}")
    @DisplayName("설정한 상태에 맞는 상태 글자와 변경 시각으로 응답한다 (결항 글자는 가정한 값)")
    @CsvSource(nullValues = "null", value = {
            "NORMAL, null, null, null",
            "DELAYED, 지연, DELAY, 0700",
            "DELAYED_NO_TIME, 지연, DELAY, null",
            "CANCELLED, 결항, CANCELLED, null"
    })
    void respondsWithConfiguredStatus(MockKacStatus mockStatus, String rmkKor, String rmkEng, String etd)
            throws Exception {
        givenDeparture(LocalDateTime.of(2026, 12, 21, 6, 30));

        request(mockStatus, "schFln=KE1013&schAirCode=GMP&schIOType=O&type=json")
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.response.header.resultCode").value("00"))
                .andExpect(jsonPath("$.response.body.totalCount").value(1))
                .andExpect(jsonPath(ITEM + ".airFln").value("KE1013"))
                .andExpect(jsonPath(ITEM + ".std").value("0630"))
                .andExpect(jsonPath(ITEM + ".etd").value(etd))
                .andExpect(jsonPath(ITEM + ".rmkKor").value(rmkKor))
                .andExpect(jsonPath(ITEM + ".rmkEng").value(rmkEng))
                .andExpect(jsonPath(ITEM + ".io").value("O"))
                .andExpect(jsonPath(ITEM + ".line").value("국내"))
                .andExpect(jsonPath(ITEM + ".city").value("CJU"))
                .andExpect(jsonPath(ITEM + ".airport").value("GMP"));
    }

    @Test
    @DisplayName("값이 없는 필드도 빼지 않고 실제 응답처럼 null로 보낸다")
    void keepsNullFields() throws Exception {
        givenDeparture(LocalDateTime.of(2026, 12, 21, 6, 30));

        request(MockKacStatus.NORMAL, "schFln=KE1013&schAirCode=GMP&schIOType=O")
                .andExpect(jsonPath(ITEM).value(hasEntry("rmkKor", null)))
                .andExpect(jsonPath(ITEM).value(hasEntry("etd", null)));
    }

    @Test
    @DisplayName("지연 시각이 자정을 넘으면 다음 날 시각(HHmm)으로 보낸다")
    void delayedPastMidnight() throws Exception {
        givenDeparture(LocalDateTime.of(2026, 12, 21, 23, 50));

        request(MockKacStatus.DELAYED, "schFln=KE1013&schAirCode=GMP&schIOType=O")
                .andExpect(jsonPath(ITEM + ".std").value("2350"))
                .andExpect(jsonPath(ITEM + ".etd").value("0020"));
    }

    @ParameterizedTest(name = "{0}")
    @DisplayName("없는 편명, 다른 공항, 도착편이면 실제 0건 응답과 똑같은 모양으로 응답한다")
    @CsvSource({
            "schFln=KE9999&schAirCode=GMP&schIOType=O",
            "schFln=KE1013&schAirCode=CJU&schIOType=O",
            "schFln=KE1013&schAirCode=GMP&schIOType=I"
    })
    void noResultLooksLikeRealResponse(String query) throws Exception {
        givenDeparture(LocalDateTime.of(2026, 12, 21, 6, 30));
        String realNoResult = new ClassPathResource("kac/kac-sample-no-result.json")
                .getContentAsString(StandardCharsets.UTF_8);

        request(MockKacStatus.NORMAL, query)
                .andExpect(status().isOk())
                .andExpect(content().json(realNoResult, JsonCompareMode.STRICT));
    }

    @Test
    @DisplayName("편명(schFln)을 보내지 않으면 400을 돌려준다")
    void returns400WithoutFlightNo() throws Exception {
        request(MockKacStatus.NORMAL, "schAirCode=GMP&schIOType=O")
                .andExpect(status().isBadRequest());
    }

    // KE1013 김포 출발편만 있는 상태
    private void givenDeparture(LocalDateTime depTime) {
        MockKacFlight flight = mock(MockKacFlight.class);
        when(flight.getOpsFlightNo()).thenReturn("KE1013");
        when(flight.getDepAirport()).thenReturn("GMP");
        when(flight.getArrAirport()).thenReturn("CJU");
        when(flight.getDepTime()).thenReturn(depTime);
        when(mockKacMapper.findDepartures("KE1013", "GMP")).thenReturn(List.of(flight));
    }

    private ResultActions request(MockKacStatus mockStatus, String query) throws Exception {
        return MockMvcBuilders.standaloneSetup(new MockKacController(mockKacMapper, mockStatus, 0)).build()
                .perform(get("/mock-kac/info?" + query));
    }
}
