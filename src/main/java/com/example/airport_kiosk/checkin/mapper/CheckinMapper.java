package com.example.airport_kiosk.checkin.mapper;

import com.example.airport_kiosk.checkin.vo.CheckinVO;
import org.apache.ibatis.annotations.Mapper;
import org.apache.ibatis.annotations.Param;

@Mapper
public interface CheckinMapper {

    int countByPnr(@Param("pnr") String pnr);

    /** 체크인 기록을 저장한다. 저장 전에 시퀀스 값을 checkin.checkinId에 채운다 */
    void insert(CheckinVO checkin);
}
