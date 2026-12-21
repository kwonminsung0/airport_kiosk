package com.example.airport_kiosk.airportinfo.mock;

import lombok.Getter;
import lombok.RequiredArgsConstructor;

/** 가상 공항공사 API가 응답할 운항 상태 (설정 mock.kac.status). 여기에 없는 값을 설정하면 애플리케이션이 시작되지 않는다 */
@Getter
@RequiredArgsConstructor
public enum MockKacStatus {
    // 실제 응답에서 아직 수속 전인 편은 상태 글자가 null이다
    NORMAL(null, null),
    // 지연이고 변경 시각이 있는 경우
    DELAYED("지연", "DELAY"),
    // 지연이지만 변경 시각이 아직 없는 경우. 실제 응답의 출발 전 지연 편과 같은 모양이다
    DELAYED_NO_TIME("지연", "DELAY"),
    // "결항"과 "CANCELLED"는 실제 응답에서 아직 확인하지 못한 가정한 글자다
    CANCELLED("결항", "CANCELLED");

    private final String rmkKor;
    private final String rmkEng;
}
