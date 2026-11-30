package com.example.airport_kiosk.checkin.mapper;

import com.example.airport_kiosk.checkin.dto.BoardingPassResponse;
import com.example.airport_kiosk.checkin.vo.BoardingPassVO;
import org.apache.ibatis.annotations.Mapper;
import org.apache.ibatis.annotations.Param;

@Mapper
public interface BoardingPassMapper {

    void insert(BoardingPassVO boardingPass);

    /** 탑승권 번호로 탑승권에 표시할 정보를 조회한다. 없으면 null */
    BoardingPassResponse findByBoardingPassNo(@Param("boardingPassNo") String boardingPassNo);

    /** 예약번호로 발급된 탑승권 번호를 조회한다. 체크인 전이면 null */
    String findBoardingPassNoByPnr(@Param("pnr") String pnr);
}
