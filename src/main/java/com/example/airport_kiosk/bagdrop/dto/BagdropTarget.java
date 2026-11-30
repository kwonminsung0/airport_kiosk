package com.example.airport_kiosk.bagdrop.dto;

import java.time.LocalDateTime;
import lombok.AllArgsConstructor;
import lombok.Getter;
import lombok.NoArgsConstructor;

/**
 * 백드랍할 탑승권의 정보. 탑승권·체크인·항공편·좌석·수하물을 조인한 결과를 MyBatis가 바로 채운다 (서버 안에서만 쓴다).
 * 예약번호(pnr)와 성은 항공사에 허용량을 물을 때 쓰므로 담지만, 응답으로 내보내지 않는다
 */
@Getter
@NoArgsConstructor
@AllArgsConstructor
public class BagdropTarget {

    private String boardingPassNo;
    private String pnr;
    private String lastName;
    private String firstName;
    private String flightNo;
    private String depAirport;
    private String arrAirport;
    private LocalDateTime depTime;
    private String seatNo;
    private String tagNo; // 수하물을 아직 등록하지 않았으면 null
}
