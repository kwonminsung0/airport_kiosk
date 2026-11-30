package com.example.airport_kiosk.bagdrop.mapper;

import com.example.airport_kiosk.bagdrop.dto.BagdropTarget;
import com.example.airport_kiosk.bagdrop.vo.BaggageVO;
import org.apache.ibatis.annotations.Mapper;
import org.apache.ibatis.annotations.Param;

@Mapper
public interface BaggageMapper {

    /** 탑승권 번호로 백드랍할 정보와 등록된 태그 번호를 조회한다. 탑승권이 없으면 null */
    BagdropTarget findTargetByBoardingPassNo(@Param("boardingPassNo") String boardingPassNo);

    /** 다음 수하물 번호를 시퀀스에서 받는다. 태그 번호를 이 번호로 만들기 위해 저장 전에 따로 받는다 */
    Long nextBaggageId();

    void insert(BaggageVO baggage);
}
