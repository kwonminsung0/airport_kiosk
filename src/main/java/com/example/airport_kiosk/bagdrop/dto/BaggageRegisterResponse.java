package com.example.airport_kiosk.bagdrop.dto;

import java.math.BigDecimal;
import lombok.AllArgsConstructor;
import lombok.Getter;

/** 수하물 등록 응답. 태그에 표시할 정보와 판정에 쓴 허용량을 담는다. 예약번호(pnr)는 담지 않는다 */
@Getter
@AllArgsConstructor
public class BaggageRegisterResponse {

    private String tagNo;
    private BigDecimal weightKg;
    private int baggageAllowanceKg;
    private String lastName;
    private String firstName;
    private String flightNo;
    private String depAirport;
    private String arrAirport;
}
