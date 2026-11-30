package com.example.airport_kiosk.bagdrop.service.impl;

import com.example.airport_kiosk.bagdrop.dto.BagdropTarget;
import com.example.airport_kiosk.bagdrop.dto.BoardingPassVerifyResponse;
import com.example.airport_kiosk.bagdrop.mapper.BaggageMapper;
import com.example.airport_kiosk.bagdrop.service.BagdropService;
import com.example.airport_kiosk.common.exception.BusinessException;
import com.example.airport_kiosk.common.exception.ErrorCode;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Service;

/** 셀프 백드랍 업무. 탑승권 확인(B-1) */
@Service
@RequiredArgsConstructor
public class BagdropServiceImpl implements BagdropService {

    private final BaggageMapper baggageMapper;

    // 탑승권은 체크인 때만 생기므로, 탑승권이 있으면 체크인을 마친 승객이다
    // 이미 수하물을 등록했어도 오류가 아니라 상태로 보고 태그 번호를 함께 알려 준다
    @Override
    public BoardingPassVerifyResponse verifyBoardingPass(String boardingPassNo) {
        return BoardingPassVerifyResponse.from(findTarget(boardingPassNo));
    }

    private BagdropTarget findTarget(String boardingPassNo) {
        BagdropTarget target = baggageMapper.findTargetByBoardingPassNo(boardingPassNo);
        if (target == null) {
            throw new BusinessException(ErrorCode.BOARDING_PASS_NOT_FOUND);
        }
        return target;
    }
}
