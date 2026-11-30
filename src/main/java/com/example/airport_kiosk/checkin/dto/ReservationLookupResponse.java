package com.example.airport_kiosk.checkin.dto;

import com.example.airport_kiosk.airline.client.AirlineReservation;
import java.time.LocalDateTime;
import lombok.AllArgsConstructor;
import lombok.Getter;

/** 예약 조회 응답. 이미 체크인한 예약도 오류가 아니라 상태(checkedIn·boardingPassNo)로 돌려준다 */
@Getter
@AllArgsConstructor
public class ReservationLookupResponse {

    private String pnr;
    private String lastName;
    private String firstName;
    private Long flightId;
    private String flightNo;
    private String depAirport;
    private String arrAirport;
    private LocalDateTime depTime;
    private String gate;
    private boolean checkedIn;
    private String boardingPassNo; // 체크인 전이면 null

    /** boardingPassNo가 있으면 이미 체크인한 예약이다 */
    public static ReservationLookupResponse from(AirlineReservation reservation, String boardingPassNo) {
        return new ReservationLookupResponse(
                reservation.getPnr(),
                reservation.getLastName(),
                reservation.getFirstName(),
                reservation.getFlightId(),
                reservation.getFlightNo(),
                reservation.getDepAirport(),
                reservation.getArrAirport(),
                reservation.getDepTime(),
                reservation.getGate(),
                boardingPassNo != null,
                boardingPassNo);
    }
}
