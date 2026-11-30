package com.example.airport_kiosk.bagdrop.dto;

import java.time.LocalDateTime;
import lombok.AllArgsConstructor;
import lombok.Getter;

/**
 * 탑승권 확인 응답. 예약번호(pnr)는 성과 함께 예약 조회에 쓰이는 값이라 담지 않는다.
 * 이미 수하물을 등록했으면 오류가 아니라 상태로 보고 태그 번호를 담는다 (아직이면 null)
 */
@Getter
@AllArgsConstructor
public class BoardingPassVerifyResponse {

    private String boardingPassNo;
    private String lastName;
    private String firstName;
    private String flightNo;
    private String depAirport;
    private String arrAirport;
    private LocalDateTime depTime;
    private String seatNo;
    private String tagNo;

    public static BoardingPassVerifyResponse from(BagdropTarget target) {
        return new BoardingPassVerifyResponse(
                target.getBoardingPassNo(),
                target.getLastName(),
                target.getFirstName(),
                target.getFlightNo(),
                target.getDepAirport(),
                target.getArrAirport(),
                target.getDepTime(),
                target.getSeatNo(),
                target.getTagNo());
    }
}
