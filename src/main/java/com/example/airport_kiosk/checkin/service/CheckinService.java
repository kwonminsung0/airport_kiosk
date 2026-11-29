package com.example.airport_kiosk.checkin.service;

import com.example.airport_kiosk.checkin.dto.BoardingPassResponse;
import com.example.airport_kiosk.checkin.dto.ReservationLookupResponse;

public interface CheckinService {

    /** 예약을 조회하고 지금 체크인할 수 있는지 확인한다 */
    ReservationLookupResponse lookupReservation(String pnr, String lastName);

    /** 예약을 항공사에서 다시 확인한 뒤 좌석 배정·체크인·탑승권 발급을 하고 탑승권을 돌려준다 */
    BoardingPassResponse checkin(String pnr, String lastName, Long seatId);

    /** 탑승권 번호로 탑승권을 조회한다 */
    BoardingPassResponse getBoardingPass(String boardingPassNo);
}
