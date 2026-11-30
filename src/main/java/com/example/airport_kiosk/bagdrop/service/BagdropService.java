package com.example.airport_kiosk.bagdrop.service;

import com.example.airport_kiosk.bagdrop.dto.BaggageRegisterResponse;
import com.example.airport_kiosk.bagdrop.dto.BoardingPassVerifyResponse;
import java.math.BigDecimal;

public interface BagdropService {

    /** 체크인을 마친 탑승권인지 확인하고, 승객·항공편 정보와 등록된 태그 번호를 돌려준다 */
    BoardingPassVerifyResponse verifyBoardingPass(String boardingPassNo);

    /** 항공사에서 받은 허용량으로 무게를 판정하고, 허용량 이하이면 수하물을 저장해 태그 번호를 발급한다 */
    BaggageRegisterResponse registerBaggage(String boardingPassNo, BigDecimal weightKg);
}
