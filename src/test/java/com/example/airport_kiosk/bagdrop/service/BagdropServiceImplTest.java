package com.example.airport_kiosk.bagdrop.service;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.doThrow;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.when;

import com.example.airport_kiosk.airline.client.AirlineClient;
import com.example.airport_kiosk.airline.client.AirlineReservation;
import com.example.airport_kiosk.bagdrop.dto.BagdropTarget;
import com.example.airport_kiosk.bagdrop.dto.BaggageRegisterResponse;
import com.example.airport_kiosk.bagdrop.dto.BoardingPassVerifyResponse;
import com.example.airport_kiosk.bagdrop.mapper.BaggageMapper;
import com.example.airport_kiosk.bagdrop.service.impl.BagdropServiceImpl;
import com.example.airport_kiosk.bagdrop.vo.BaggageVO;
import com.example.airport_kiosk.common.exception.BusinessException;
import com.example.airport_kiosk.common.exception.ErrorCode;
import java.math.BigDecimal;
import java.time.Clock;
import java.time.LocalDateTime;
import java.time.ZoneId;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;
import org.junit.jupiter.params.provider.EnumSource;
import org.mockito.ArgumentCaptor;
import org.springframework.dao.DuplicateKeyException;

class BagdropServiceImplTest {

    private static final String PASS_NO = "H7KQ3XW2PA";
    private static final LocalDateTime DEP_TIME = LocalDateTime.of(2026, 11, 30, 18, 0);
    private static final LocalDateTime NOW = LocalDateTime.of(2026, 11, 30, 14, 0);
    private static final ZoneId SEOUL = ZoneId.of("Asia/Seoul");

    private final BaggageMapper baggageMapper = mock(BaggageMapper.class);
    private final AirlineClient airlineClient = mock(AirlineClient.class);
    private final BagdropService bagdropService = new BagdropServiceImpl(baggageMapper, airlineClient,
            Clock.fixed(NOW.atZone(SEOUL).toInstant(), SEOUL));

    // ---- 탑승권 확인 (B-1) ----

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
        verifyNoInteractions(airlineClient);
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

    // ---- 수하물 등록·태그 발급 (B-2, B-3) ----

    @ParameterizedTest(name = "허용량 {0}kg, 무게 {1}kg")
    @DisplayName("무게가 허용량 이하이면(같은 무게 포함) 수하물을 저장하고 시퀀스 번호로 만든 숫자 10자리 태그를 발급한다")
    @CsvSource({"23, 23.0", "23, 23", "23, 0.1", "15, 15.0"})
    void registersBaggageWithinAllowance(int allowanceKg, String weightKg) {
        givenRegistrable(allowanceKg);
        when(baggageMapper.nextBaggageId()).thenReturn(42L);

        BaggageRegisterResponse response = bagdropService.registerBaggage(PASS_NO, new BigDecimal(weightKg));

        ArgumentCaptor<BaggageVO> saved = ArgumentCaptor.forClass(BaggageVO.class);
        verify(baggageMapper).insert(saved.capture());
        assertThat(saved.getValue().getBaggageId()).isEqualTo(42L);
        assertThat(saved.getValue().getBoardingPassNo()).isEqualTo(PASS_NO);
        assertThat(saved.getValue().getWeightKg()).isEqualByComparingTo(weightKg);
        assertThat(saved.getValue().getTagNo()).isEqualTo("0000000042");
        assertThat(saved.getValue().getRegisteredAt()).isEqualTo(NOW);
        assertThat(response.getTagNo()).isEqualTo("0000000042");
        assertThat(response.getWeightKg()).isEqualByComparingTo(weightKg);
        assertThat(response.getBaggageAllowanceKg()).isEqualTo(allowanceKg);
        assertThat(response.getLastName()).isEqualTo("YOON");
        assertThat(response.getFlightNo()).isEqualTo("ZZ101");
        assertThat(response.getArrAirport()).isEqualTo("NRT");
    }

    @Test
    @DisplayName("응답과 저장하는 무게는 소수 첫째 자리로 맞춘다 (22 → 22.0, 1E+1 → 10.0)")
    void normalizesWeightScale() {
        givenRegistrable(23);
        when(baggageMapper.nextBaggageId()).thenReturn(1L);

        assertThat(bagdropService.registerBaggage(PASS_NO, new BigDecimal("22")).getWeightKg())
                .hasToString("22.0");
        assertThat(bagdropService.registerBaggage(PASS_NO, new BigDecimal("1E+1")).getWeightKg())
                .hasToString("10.0");
    }

    @Test
    @DisplayName("항공사에는 체크인 때 저장한 예약번호와 성으로 허용량을 묻는다")
    void asksAirlineWithCheckinPnrAndLastName() {
        givenRegistrable(23);
        when(baggageMapper.nextBaggageId()).thenReturn(1L);

        bagdropService.registerBaggage(PASS_NO, new BigDecimal("20.0"));

        verify(airlineClient).findReservation("STU111", "YOON");
    }

    @ParameterizedTest(name = "허용량 {0}kg, 무게 {1}kg → {2}")
    @DisplayName("허용량을 넘으면 저장하지 않고 OVERWEIGHT와 초과 무게(불필요한 0·지수 표기 없이)를 안내한다")
    @CsvSource(delimiter = '|', value = {
            "23 | 33.0 | 무료 수하물 허용량(23kg)을 10kg 초과했습니다. 짐을 줄이거나 카운터로 문의해 주세요.",
            "23 | 23.1 | 무료 수하물 허용량(23kg)을 0.1kg 초과했습니다. 짐을 줄이거나 카운터로 문의해 주세요.",
            "23 | 25.5 | 무료 수하물 허용량(23kg)을 2.5kg 초과했습니다. 짐을 줄이거나 카운터로 문의해 주세요.",
            "15 | 15.1 | 무료 수하물 허용량(15kg)을 0.1kg 초과했습니다. 짐을 줄이거나 카운터로 문의해 주세요."
    })
    void rejectsOverweight(int allowanceKg, String weightKg, String expectedMessage) {
        givenRegistrable(allowanceKg);

        assertThatThrownBy(() -> bagdropService.registerBaggage(PASS_NO, new BigDecimal(weightKg)))
                .isInstanceOfSatisfying(BusinessException.class, e -> {
                    assertThat(e.getErrorCode()).isEqualTo(ErrorCode.OVERWEIGHT);
                    assertThat(e.getMessage()).isEqualTo(expectedMessage);
                });
        verify(baggageMapper, never()).nextBaggageId();
        verify(baggageMapper, never()).insert(any());
    }

    @Test
    @DisplayName("없는 탑승권 번호로 등록하면 BOARDING_PASS_NOT_FOUND이고 항공사를 부르지 않는다")
    void rejectsMissingBoardingPass() {
        when(baggageMapper.findTargetByBoardingPassNo(PASS_NO)).thenReturn(null);

        assertRegisterErrorCode(ErrorCode.BOARDING_PASS_NOT_FOUND);
        verifyNoInteractions(airlineClient);
    }

    @Test
    @DisplayName("이미 수하물을 등록한 탑승권이면 BAGGAGE_ALREADY_REGISTERED이고 항공사를 부르지 않는다")
    void rejectsAlreadyRegisteredBeforeAirline() {
        when(baggageMapper.findTargetByBoardingPassNo(PASS_NO)).thenReturn(target("0000000001"));

        assertRegisterErrorCode(ErrorCode.BAGGAGE_ALREADY_REGISTERED);
        verifyNoInteractions(airlineClient);
        verify(baggageMapper, never()).insert(any());
    }

    @ParameterizedTest(name = "{0}")
    @DisplayName("항공사 조회가 실패하면 그 오류를 그대로 전달하고 저장하지 않는다")
    @EnumSource(value = ErrorCode.class, names = {"RESERVATION_NOT_FOUND", "AIRLINE_ERROR", "AIRLINE_TIMEOUT"})
    void propagatesAirlineError(ErrorCode errorCode) {
        when(baggageMapper.findTargetByBoardingPassNo(PASS_NO)).thenReturn(target(null));
        when(airlineClient.findReservation("STU111", "YOON")).thenThrow(new BusinessException(errorCode));

        assertRegisterErrorCode(errorCode);
        verify(baggageMapper, never()).insert(any());
    }

    @Test
    @DisplayName("확인 뒤 저장 사이에 같은 탑승권이 먼저 등록돼 UNIQUE에 걸리면 BAGGAGE_ALREADY_REGISTERED로 바꾼다")
    void convertsDuplicateKeyToAlreadyRegistered() {
        givenRegistrable(23);
        when(baggageMapper.nextBaggageId()).thenReturn(1L);
        doThrow(new DuplicateKeyException("UK_BAGGAGE_BOARDING_PASS")).when(baggageMapper).insert(any());

        assertRegisterErrorCode(ErrorCode.BAGGAGE_ALREADY_REGISTERED);
    }

    private void givenRegistrable(int allowanceKg) {
        when(baggageMapper.findTargetByBoardingPassNo(PASS_NO)).thenReturn(target(null));
        when(airlineClient.findReservation("STU111", "YOON")).thenReturn(new AirlineReservation(
                "STU111", "YOON", "SEOYEON", allowanceKg, 1L, "ZZ101", "ICN", "NRT", DEP_TIME, "12"));
    }

    private void assertRegisterErrorCode(ErrorCode expected) {
        assertThatThrownBy(() -> bagdropService.registerBaggage(PASS_NO, new BigDecimal("20.0")))
                .isInstanceOf(BusinessException.class)
                .extracting("errorCode").isEqualTo(expected);
    }

    private BagdropTarget target(String tagNo) {
        return new BagdropTarget(PASS_NO, "STU111", "YOON", "SEOYEON", "ZZ101", "ICN", "NRT", DEP_TIME, "2B", tagNo);
    }
}
