package com.example.airport_kiosk.checkin.vo;

import java.time.LocalDateTime;
import lombok.AllArgsConstructor;
import lombok.Getter;
import lombok.NoArgsConstructor;

/** CHECKIN 테이블의 한 행. checkinId는 저장할 때 MyBatis가 시퀀스 값으로 채운다 */
@Getter
@NoArgsConstructor
@AllArgsConstructor
public class CheckinVO {

    private Long checkinId;
    private String pnr;
    private String lastName;
    private String firstName;
    private Long flightId;
    private Long seatId;
    private LocalDateTime checkedInAt;
}
