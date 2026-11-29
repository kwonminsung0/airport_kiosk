package com.example.airport_kiosk.checkin.vo;

import java.time.LocalDateTime;
import lombok.AllArgsConstructor;
import lombok.Getter;
import lombok.NoArgsConstructor;

/** BOARDING_PASS 테이블의 한 행 */
@Getter
@NoArgsConstructor
@AllArgsConstructor
public class BoardingPassVO {

    private String boardingPassNo;
    private Long checkinId;
    private String gate;
    private LocalDateTime boardingTime;
    private LocalDateTime issuedAt;
}
