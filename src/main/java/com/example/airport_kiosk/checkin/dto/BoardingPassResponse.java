package com.example.airport_kiosk.checkin.dto;

import java.time.LocalDateTime;
import lombok.AllArgsConstructor;
import lombok.Getter;
import lombok.NoArgsConstructor;

/**
 * 탑승권 응답. 여러 테이블을 조인한 조회 결과를 MyBatis가 바로 채운다 (테이블 1:1이 아니라 VO로 두지 않는다).
 * 예약번호(pnr)는 성과 함께 예약 조회에 쓰이는 값이라 담지 않는다
 */
@Getter
@NoArgsConstructor
@AllArgsConstructor
public class BoardingPassResponse {

    private String boardingPassNo;
    private String lastName;
    private String firstName;
    private String flightNo;
    private String depAirport;
    private String arrAirport;
    private LocalDateTime depTime;
    private String seatNo;
    private String gate;
    private LocalDateTime boardingTime;
}
