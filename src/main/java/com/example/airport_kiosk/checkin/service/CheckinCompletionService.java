package com.example.airport_kiosk.checkin.service;

import com.example.airport_kiosk.airline.client.AirlineReservation;

public interface CheckinCompletionService {

    /**
     * 좌석 배정, 체크인 기록, 탑승권 생성을 하나의 트랜잭션으로 처리하고 탑승권 번호를 돌려준다.
     * 항공사에서 다시 확인한 예약을 받는다 (항공사 호출은 이 트랜잭션 밖에서 한다)
     */
    String complete(AirlineReservation reservation, Long seatId);
}
