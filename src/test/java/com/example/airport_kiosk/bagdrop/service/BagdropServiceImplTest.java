package com.example.airport_kiosk.bagdrop.service;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;

import com.example.airport_kiosk.bagdrop.dto.BagdropTarget;
import com.example.airport_kiosk.bagdrop.dto.BoardingPassVerifyResponse;
import com.example.airport_kiosk.bagdrop.mapper.BaggageMapper;
import com.example.airport_kiosk.bagdrop.service.impl.BagdropServiceImpl;
import com.example.airport_kiosk.common.exception.BusinessException;
import com.example.airport_kiosk.common.exception.ErrorCode;
import java.time.LocalDateTime;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

class BagdropServiceImplTest {

    private static final String PASS_NO = "H7KQ3XW2PA";
    private static final LocalDateTime DEP_TIME = LocalDateTime.of(2026, 11, 30, 18, 0);

    private final BaggageMapper baggageMapper = mock(BaggageMapper.class);
    private final BagdropService bagdropService = new BagdropServiceImpl(baggageMapper);

    @Test
    @DisplayName("체크인을 마친 탑승권이면 승객·항공편·좌석 정보를 돌려주고, 수하물이 없으면 태그 번호는 null이다")
    void verifiesBoardingPassWithoutBaggage() {
        when(baggageMapper.findTargetByBoardingPassNo(PASS_NO)).thenReturn(target(null));

        BoardingPassVerifyResponse response = bagdropService.verifyBoardingPass(PASS_NO);

        assertThat(response.getBoardingPassNo()).isEqualTo(PASS_NO);
        assertThat(response.getLastName()).isEqualTo("YOON");
        assertThat(response.getFirstName()).isEqualTo("SEOYEON");
        assertThat(response.getFlightNo()).isEqualTo("ZZ101");
        assertThat(response.getDepAirport()).isEqualTo("ICN");
        assertThat(response.getArrAirport()).isEqualTo("NRT");
        assertThat(response.getDepTime()).isEqualTo(DEP_TIME);
        assertThat(response.getSeatNo()).isEqualTo("2B");
        assertThat(response.getTagNo()).isNull();
    }

    @Test
    @DisplayName("이미 수하물을 등록한 탑승권이면 오류가 아니라 태그 번호를 함께 돌려준다")
    void verifiesBoardingPassWithBaggage() {
        when(baggageMapper.findTargetByBoardingPassNo(PASS_NO)).thenReturn(target("0000000001"));

        assertThat(bagdropService.verifyBoardingPass(PASS_NO).getTagNo()).isEqualTo("0000000001");
    }

    @Test
    @DisplayName("없는 탑승권 번호면 BOARDING_PASS_NOT_FOUND가 발생한다")
    void throwsWhenBoardingPassMissing() {
        when(baggageMapper.findTargetByBoardingPassNo("NOSUCHPASS")).thenReturn(null);

        assertThatThrownBy(() -> bagdropService.verifyBoardingPass("NOSUCHPASS"))
                .isInstanceOf(BusinessException.class)
                .extracting("errorCode").isEqualTo(ErrorCode.BOARDING_PASS_NOT_FOUND);
    }

    private BagdropTarget target(String tagNo) {
        return new BagdropTarget(PASS_NO, "STU111", "YOON", "SEOYEON", "ZZ101", "ICN", "NRT", DEP_TIME, "2B", tagNo);
    }
}
