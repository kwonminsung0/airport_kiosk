package com.example.airport_kiosk.airportinfo.dto;

import java.time.LocalTime;
import lombok.AllArgsConstructor;
import lombok.Getter;

/** 운항 상태 조회 결과. 연계에 실패해도 오류가 아니라 UNKNOWN으로 돌려준다 (F-4) */
@Getter
@AllArgsConstructor
public class FlightStatusResponse {

    private FlightStatus status;
    // 지연일 때의 변경 시각. 지연이어도 공항공사가 아직 정하지 않았으면 null이다
    private LocalTime changedTime;

    public static FlightStatusResponse unknown() {
        return new FlightStatusResponse(FlightStatus.UNKNOWN, null);
    }
}
