package com.example.airport_kiosk.bagdrop.controller;

import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.when;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import com.example.airport_kiosk.bagdrop.dto.BaggageRegisterResponse;
import com.example.airport_kiosk.bagdrop.dto.BoardingPassVerifyResponse;
import com.example.airport_kiosk.bagdrop.service.BagdropService;
import com.example.airport_kiosk.common.exception.BusinessException;
import com.example.airport_kiosk.common.exception.ErrorCode;
import java.math.BigDecimal;
import java.time.LocalDateTime;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;
import org.junit.jupiter.params.provider.ValueSource;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.webmvc.test.autoconfigure.WebMvcTest;
import org.springframework.http.MediaType;
import org.springframework.test.context.bean.override.mockito.MockitoBean;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.ResultActions;

@WebMvcTest(BagdropController.class)
class BagdropControllerTest {

    private static final String PASS_MESSAGE = "탑승권 번호는 영문·숫자 10자리로 입력해 주세요.";
    private static final String WEIGHT_MESSAGE = "무게는 0.1kg부터 99.9kg까지 소수 첫째 자리까지 입력해 주세요.";

    @Autowired
    private MockMvc mockMvc;

    @MockitoBean
    private BagdropService bagdropService;

    // ---- 탑승권 확인 (POST /api/bagdrop/boarding-passes/verify) ----

    @Test
    @DisplayName("탑승권 확인에 성공하면 200과 승객·항공편 정보를 응답하고 예약번호는 담지 않는다")
    void verifiesBoardingPass() throws Exception {
        when(bagdropService.verifyBoardingPass("H7KQ3XW2PA")).thenReturn(verifyResponse(null));

        requestVerify("{\"boardingPassNo\":\"H7KQ3XW2PA\"}")
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.boardingPassNo").value("H7KQ3XW2PA"))
                .andExpect(jsonPath("$.lastName").value("YOON"))
                .andExpect(jsonPath("$.seatNo").value("2B"))
                .andExpect(jsonPath("$.depTime").value("2026-11-30T18:00:00"))
                .andExpect(jsonPath("$.tagNo").isEmpty())
                .andExpect(jsonPath("$.pnr").doesNotExist());
    }

    @Test
    @DisplayName("이미 수하물을 등록한 탑승권이면 200과 태그 번호를 응답한다")
    void verifiesBoardingPassWithTagNo() throws Exception {
        when(bagdropService.verifyBoardingPass("H7KQ3XW2PA")).thenReturn(verifyResponse("0000000001"));

        requestVerify("{\"boardingPassNo\":\"H7KQ3XW2PA\"}")
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.tagNo").value("0000000001"));
    }

    @Test
    @DisplayName("탑승권 번호는 앞뒤 공백을 지우고 대문자로 바꿔서 확인한다")
    void normalizesBoardingPassNo() throws Exception {
        when(bagdropService.verifyBoardingPass(anyString())).thenReturn(verifyResponse(null));

        requestVerify("{\"boardingPassNo\":\" h7kq3xw2pa \"}").andExpect(status().isOk());

        verify(bagdropService).verifyBoardingPass("H7KQ3XW2PA");
    }

    @ParameterizedTest(name = "[{0}]")
    @DisplayName("탑승권 번호가 비었거나 영문·숫자 10자리가 아니면 400이고 서비스를 부르지 않는다")
    @ValueSource(strings = {
            "{}",
            "{\"boardingPassNo\":\"\"}",
            "{\"boardingPassNo\":\"H7KQ3XW2P\"}",
            "{\"boardingPassNo\":\"H7KQ3XW2PAB\"}",
            "{\"boardingPassNo\":\"H7KQ3XW2P-\"}"
    })
    void rejectsInvalidBoardingPassNo(String body) throws Exception {
        requestVerify(body)
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.code").value("INVALID_INPUT"))
                .andExpect(jsonPath("$.message").value(PASS_MESSAGE));
        verifyNoInteractions(bagdropService);
    }

    @Test
    @DisplayName("없는 탑승권 번호면 404와 BOARDING_PASS_NOT_FOUND를 응답한다")
    void respondsBoardingPassNotFound() throws Exception {
        when(bagdropService.verifyBoardingPass("NOSUCHPASS"))
                .thenThrow(new BusinessException(ErrorCode.BOARDING_PASS_NOT_FOUND));

        requestVerify("{\"boardingPassNo\":\"NOSUCHPASS\"}")
                .andExpect(status().isNotFound())
                .andExpect(jsonPath("$.code").value("BOARDING_PASS_NOT_FOUND"))
                .andExpect(jsonPath("$.message").value(ErrorCode.BOARDING_PASS_NOT_FOUND.getMessage()));
    }

    // ---- 수하물 등록·태그 발급 (POST /api/bagdrop/baggages) ----

    @Test
    @DisplayName("수하물을 등록하면 201과 태그 번호·무게·허용량을 응답하고 예약번호는 담지 않는다")
    void registersBaggage() throws Exception {
        when(bagdropService.registerBaggage(any(), any())).thenReturn(registerResponse());

        register("{\"boardingPassNo\":\"H7KQ3XW2PA\",\"weightKg\":23.0}")
                .andExpect(status().isCreated())
                .andExpect(jsonPath("$.tagNo").value("0000000042"))
                .andExpect(jsonPath("$.weightKg").value(23.0))
                .andExpect(jsonPath("$.baggageAllowanceKg").value(23))
                .andExpect(jsonPath("$.lastName").value("YOON"))
                .andExpect(jsonPath("$.arrAirport").value("NRT"))
                .andExpect(jsonPath("$.pnr").doesNotExist());
    }

    @Test
    @DisplayName("수하물 등록도 탑승권 번호를 앞뒤 공백 제거·대문자로 정리하고, 무게는 BigDecimal 그대로 넘긴다")
    void normalizesRegisterRequest() throws Exception {
        when(bagdropService.registerBaggage(any(), any())).thenReturn(registerResponse());

        register("{\"boardingPassNo\":\" h7kq3xw2pa \",\"weightKg\":23.5}").andExpect(status().isCreated());

        verify(bagdropService).registerBaggage("H7KQ3XW2PA", new BigDecimal("23.5"));
    }

    @ParameterizedTest(name = "{0}")
    @DisplayName("무게 경계값 0.1kg·99.9kg과 정수 무게는 받는다")
    @ValueSource(strings = {"0.1", "99.9", "23"})
    void acceptsWeightBoundaries(String weight) throws Exception {
        when(bagdropService.registerBaggage(any(), any())).thenReturn(registerResponse());

        register("{\"boardingPassNo\":\"H7KQ3XW2PA\",\"weightKg\":" + weight + "}").andExpect(status().isCreated());
    }

    @ParameterizedTest(name = "weightKg {0}")
    @DisplayName("무게가 없거나 0 이하, 소수 둘째 자리(23.50처럼 끝이 0이어도), 100kg 이상이면 400이고 서비스를 부르지 않는다")
    @ValueSource(strings = {"null", "0", "0.0", "-1", "0.05", "23.55", "23.50", "100.0", "100"})
    void rejectsInvalidWeight(String weight) throws Exception {
        register("{\"boardingPassNo\":\"H7KQ3XW2PA\",\"weightKg\":" + weight + "}")
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.code").value("INVALID_INPUT"))
                .andExpect(jsonPath("$.message").value(WEIGHT_MESSAGE));
        verifyNoInteractions(bagdropService);
    }

    @Test
    @DisplayName("무게가 숫자가 아니면 400이고 서비스를 부르지 않는다")
    void rejectsNonNumericWeight() throws Exception {
        register("{\"boardingPassNo\":\"H7KQ3XW2PA\",\"weightKg\":\"abc\"}")
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.code").value("INVALID_INPUT"));
        verifyNoInteractions(bagdropService);
    }

    @Test
    @DisplayName("수하물 등록의 탑승권 번호도 확인과 같은 규칙으로 검증한다")
    void rejectsInvalidBoardingPassNoOnRegister() throws Exception {
        register("{\"boardingPassNo\":\"H7KQ\",\"weightKg\":23.0}")
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.message").value(PASS_MESSAGE));
        verifyNoInteractions(bagdropService);
    }

    @ParameterizedTest(name = "{0} → {1}")
    @DisplayName("수하물 등록 서비스의 오류를 정해진 상태와 문구로 응답한다")
    @CsvSource({
            "BOARDING_PASS_NOT_FOUND, 404",
            "RESERVATION_NOT_FOUND, 404",
            "BAGGAGE_ALREADY_REGISTERED, 409",
            "OVERWEIGHT, 422",
            "AIRLINE_ERROR, 502",
            "AIRLINE_TIMEOUT, 504"
    })
    void respondsWithRegisterError(ErrorCode code, int expectedStatus) throws Exception {
        when(bagdropService.registerBaggage(any(), any())).thenThrow(new BusinessException(code));

        register("{\"boardingPassNo\":\"H7KQ3XW2PA\",\"weightKg\":23.0}")
                .andExpect(status().is(expectedStatus))
                .andExpect(jsonPath("$.code").value(code.name()))
                .andExpect(jsonPath("$.message").value(code.getMessage()));
    }

    @Test
    @DisplayName("초과 무게 안내는 서비스가 만든 문구 그대로 422로 응답한다")
    void respondsOverweightMessage() throws Exception {
        String message = "무료 수하물 허용량(23kg)을 2.5kg 초과했습니다. 짐을 줄이거나 카운터로 문의해 주세요.";
        when(bagdropService.registerBaggage(any(), any()))
                .thenThrow(new BusinessException(ErrorCode.OVERWEIGHT, message));

        register("{\"boardingPassNo\":\"H7KQ3XW2PA\",\"weightKg\":25.5}")
                .andExpect(status().isUnprocessableContent())
                .andExpect(jsonPath("$.message").value(message));
    }

    private BaggageRegisterResponse registerResponse() {
        return new BaggageRegisterResponse("0000000042", new BigDecimal("23.0"), 23, "YOON", "SEOYEON",
                "ZZ101", "ICN", "NRT");
    }

    private ResultActions register(String body) throws Exception {
        return mockMvc.perform(post("/api/bagdrop/baggages")
                .contentType(MediaType.APPLICATION_JSON)
                .content(body));
    }

    private BoardingPassVerifyResponse verifyResponse(String tagNo) {
        return new BoardingPassVerifyResponse("H7KQ3XW2PA", "YOON", "SEOYEON", "ZZ101", "ICN", "NRT",
                LocalDateTime.of(2026, 11, 30, 18, 0), "2B", tagNo);
    }

    private ResultActions requestVerify(String body) throws Exception {
        return mockMvc.perform(post("/api/bagdrop/boarding-passes/verify")
                .contentType(MediaType.APPLICATION_JSON)
                .content(body));
    }
}
