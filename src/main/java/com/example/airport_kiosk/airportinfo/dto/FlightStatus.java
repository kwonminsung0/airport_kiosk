package com.example.airport_kiosk.airportinfo.dto;

/** 공항공사 운항정보로 판단한 운항 상태 */
public enum FlightStatus {
    NORMAL,    // 정상
    DELAYED,   // 지연 (체크인은 진행하고 변경 시각을 안내)
    CANCELLED, // 결항 (체크인 불가)
    UNKNOWN    // 확인 불가 (연계 실패·결과 없음·모르는 상태 값. 체크인은 진행)
}
