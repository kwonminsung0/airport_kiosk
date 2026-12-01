package com.example.airport_kiosk.airline.client;

/** 항공사 시스템이 오류 때 보내는 본문 { code, message }. '예약 없음' 404를 다른 404와 나누는 데 쓴다 */
record AirlineErrorResponse(String code, String message) {
}
