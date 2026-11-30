package com.example.airport_kiosk.bagdrop.controller;

import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.when;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import com.example.airport_kiosk.bagdrop.dto.BoardingPassVerifyResponse;
import com.example.airport_kiosk.bagdrop.service.BagdropService;
import com.example.airport_kiosk.common.exception.BusinessException;
import com.example.airport_kiosk.common.exception.ErrorCode;
import java.time.LocalDateTime;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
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
