package com.example.airport_kiosk.bagdrop.service;

import com.example.airport_kiosk.bagdrop.dto.BoardingPassVerifyResponse;

public interface BagdropService {

    /** 체크인을 마친 탑승권인지 확인하고, 승객·항공편 정보와 등록된 태그 번호를 돌려준다 */
    BoardingPassVerifyResponse verifyBoardingPass(String boardingPassNo);
}
