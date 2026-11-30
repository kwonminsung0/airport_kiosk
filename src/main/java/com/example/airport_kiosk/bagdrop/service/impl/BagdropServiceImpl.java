package com.example.airport_kiosk.bagdrop.service.impl;

import com.example.airport_kiosk.airline.client.AirlineClient;
import com.example.airport_kiosk.airline.client.AirlineReservation;
import com.example.airport_kiosk.bagdrop.dto.BagdropTarget;
import com.example.airport_kiosk.bagdrop.dto.BaggageRegisterResponse;
import com.example.airport_kiosk.bagdrop.dto.BoardingPassVerifyResponse;
import com.example.airport_kiosk.bagdrop.mapper.BaggageMapper;
import com.example.airport_kiosk.bagdrop.service.BagdropService;
import com.example.airport_kiosk.bagdrop.vo.BaggageVO;
import com.example.airport_kiosk.common.exception.BusinessException;
import com.example.airport_kiosk.common.exception.ErrorCode;
import java.math.BigDecimal;
import java.math.RoundingMode;
import java.time.Clock;
import java.time.LocalDateTime;
import lombok.RequiredArgsConstructor;
import org.springframework.dao.DuplicateKeyException;
import org.springframework.stereotype.Service;

/**
 * 셀프 백드랍 업무. 탑승권 확인(B-1), 무게 판정(B-2), 태그 발급(B-3).
 * 항공사 호출이 있고 저장은 INSERT 한 문장이라 트랜잭션을 걸지 않는다
 */
@Service
@RequiredArgsConstructor
public class BagdropServiceImpl implements BagdropService {

    private final BaggageMapper baggageMapper;
    private final AirlineClient airlineClient;
    private final Clock clock;

    // 탑승권은 체크인 때만 생기므로, 탑승권이 있으면 체크인을 마친 승객이다
    // 이미 수하물을 등록했어도 오류가 아니라 상태로 보고 태그 번호를 함께 알려 준다
    @Override
    public BoardingPassVerifyResponse verifyBoardingPass(String boardingPassNo) {
        return BoardingPassVerifyResponse.from(findTarget(boardingPassNo));
    }

    // 확인 순서: 탑승권 → 이미 등록했는지(외부 호출 전에 막는다) → 항공사 허용량 → 무게 판정 → 저장
    @Override
    public BaggageRegisterResponse registerBaggage(String boardingPassNo, BigDecimal weightKg) {
        BagdropTarget target = findTarget(boardingPassNo);
        if (target.getTagNo() != null) {
            throw new BusinessException(ErrorCode.BAGGAGE_ALREADY_REGISTERED);
        }
        // 허용량은 항공사 데이터라 체크인 때 저장한 예약번호·성으로 항공사에 묻는다
        AirlineReservation reservation = airlineClient.findReservation(target.getPnr(), target.getLastName());
        BigDecimal allowanceKg = BigDecimal.valueOf(reservation.getBaggageAllowanceKg());
        // 소수 첫째 자리로 맞춘다 (입력 검증을 통과한 값이라 반올림할 일이 없다: 22 → 22.0, 1E+1 → 10.0)
        BigDecimal weight = weightKg.setScale(1, RoundingMode.UNNECESSARY);
        // equals는 자릿수까지 비교해 23.0과 23을 다르게 보므로 compareTo로 값만 비교한다. 같으면 통과
        if (weight.compareTo(allowanceKg) > 0) {
            throw new BusinessException(ErrorCode.OVERWEIGHT, overweightMessage(allowanceKg, weight));
        }
        String tagNo = save(boardingPassNo, weight);
        return new BaggageRegisterResponse(tagNo, weight, reservation.getBaggageAllowanceKg(),
                target.getLastName(), target.getFirstName(),
                target.getFlightNo(), target.getDepAirport(), target.getArrAirport());
    }

    private BagdropTarget findTarget(String boardingPassNo) {
        BagdropTarget target = baggageMapper.findTargetByBoardingPassNo(boardingPassNo);
        if (target == null) {
            throw new BusinessException(ErrorCode.BOARDING_PASS_NOT_FOUND);
        }
        return target;
    }

    // 태그 번호는 수하물 번호(시퀀스)를 숫자 10자리로 만든다. 순번이라 충돌하지 않는다
    // 확인과 저장 사이에 같은 탑승권이 먼저 등록되면 UNIQUE(boarding_pass_no)가 막는다
    private String save(String boardingPassNo, BigDecimal weight) {
        Long baggageId = baggageMapper.nextBaggageId();
        String tagNo = String.format("%010d", baggageId);
        try {
            baggageMapper.insert(new BaggageVO(baggageId, boardingPassNo, weight, tagNo, LocalDateTime.now(clock)));
        } catch (DuplicateKeyException e) {
            throw new BusinessException(ErrorCode.BAGGAGE_ALREADY_REGISTERED);
        }
        return tagNo;
    }

    // 23 → "23", 2.5 → "2.5", 10.0 → "10" (stripTrailingZeros만 쓰면 10이 "1E+1"이 되므로 toPlainString으로 쓴다)
    private String overweightMessage(BigDecimal allowanceKg, BigDecimal weight) {
        BigDecimal excessKg = weight.subtract(allowanceKg);
        return "무료 수하물 허용량(" + plain(allowanceKg) + "kg)을 " + plain(excessKg)
                + "kg 초과했습니다. 짐을 줄이거나 카운터로 문의해 주세요.";
    }

    private String plain(BigDecimal value) {
        return value.stripTrailingZeros().toPlainString();
    }
}
