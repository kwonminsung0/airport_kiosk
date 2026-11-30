package com.example.airport_kiosk.bagdrop.vo;

import java.math.BigDecimal;
import java.time.LocalDateTime;
import lombok.AllArgsConstructor;
import lombok.Getter;
import lombok.NoArgsConstructor;

/** BAGGAGE 테이블의 한 행. baggageId는 저장 전에 시퀀스(SEQ_BAGGAGE)에서 받는다 */
@Getter
@NoArgsConstructor
@AllArgsConstructor
public class BaggageVO {

    private Long baggageId;
    private String boardingPassNo;
    private BigDecimal weightKg;
    private String tagNo;
    private LocalDateTime registeredAt;
}
