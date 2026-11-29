package com.example.airport_kiosk.checkin.service.impl;

import com.example.airport_kiosk.airline.client.AirlineReservation;
import com.example.airport_kiosk.checkin.mapper.BoardingPassMapper;
import com.example.airport_kiosk.checkin.mapper.CheckinMapper;
import com.example.airport_kiosk.checkin.service.CheckinCompletionService;
import com.example.airport_kiosk.checkin.service.SeatService;
import com.example.airport_kiosk.checkin.vo.BoardingPassVO;
import com.example.airport_kiosk.checkin.vo.CheckinVO;
import com.example.airport_kiosk.common.exception.BusinessException;
import com.example.airport_kiosk.common.exception.ErrorCode;
import java.security.SecureRandom;
import java.time.Clock;
import java.time.Duration;
import java.time.LocalDateTime;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.dao.DuplicateKeyException;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/**
 * 체크인의 트랜잭션 부분. CheckinServiceImpl과 다른 빈으로 둔다.
 * 같은 클래스 안에서 this로 부르면 스프링 프록시를 거치지 않아 @Transactional이 걸리지 않기 때문이다
 */
@Service
public class CheckinCompletionServiceImpl implements CheckinCompletionService {

    // 헷갈리는 0·O·1·I를 뺀 대문자·숫자 32자
    private static final String BOARDING_PASS_CHARS = "23456789ABCDEFGHJKLMNPQRSTUVWXYZ";
    private static final int BOARDING_PASS_LENGTH = 10;

    // 순번이면 번호를 하나씩 바꿔 남의 탑승권을 볼 수 있어, 예측하기 어려운 SecureRandom으로 만든다
    private final SecureRandom random = new SecureRandom();
    private final SeatService seatService;
    private final CheckinMapper checkinMapper;
    private final BoardingPassMapper boardingPassMapper;
    private final Clock clock;
    private final Duration boardingBefore;

    public CheckinCompletionServiceImpl(
            SeatService seatService,
            CheckinMapper checkinMapper,
            BoardingPassMapper boardingPassMapper,
            Clock clock,
            @Value("${checkin.boarding-before}") Duration boardingBefore) {
        this.seatService = seatService;
        this.checkinMapper = checkinMapper;
        this.boardingPassMapper = boardingPassMapper;
        this.clock = clock;
        this.boardingBefore = boardingBefore;
    }

    // 셋 중 하나라도 RuntimeException으로 끝나면 셋 모두 롤백된다
    @Override
    @Transactional
    public String complete(AirlineReservation reservation, Long seatId) {
        // ① 좌석 배정. assignSeat의 @Transactional(REQUIRED)은 새로 열지 않고 이 트랜잭션에 합류한다
        seatService.assignSeat(reservation.getFlightId(), seatId, reservation.getPnr());

        // ② 체크인 기록. 같은 예약이 동시에 들어오면 UNIQUE(pnr)가 두 번째를 막는다
        LocalDateTime now = LocalDateTime.now(clock);
        CheckinVO checkin = new CheckinVO(null, reservation.getPnr(), reservation.getLastName(),
                reservation.getFirstName(), reservation.getFlightId(), seatId, now);
        try {
            checkinMapper.insert(checkin);
        } catch (DuplicateKeyException e) {
            // 잡고 끝내면 ①의 좌석 배정이 커밋된다. 다시 던져서 ①까지 롤백한다
            // 원인 예외에는 SQL과 값(예약번호)이 들어 있을 수 있어 담지 않는다
            throw new BusinessException(ErrorCode.ALREADY_CHECKED_IN);
        }

        // ③ 탑승권 생성. 번호가 겹치면 PK 위반으로 전체가 롤백된다 (409로 바꾸지 않는다)
        String boardingPassNo = newBoardingPassNo();
        boardingPassMapper.insert(new BoardingPassVO(boardingPassNo, checkin.getCheckinId(),
                reservation.getGate(), reservation.getDepTime().minus(boardingBefore), now));
        return boardingPassNo;
    }

    private String newBoardingPassNo() {
        StringBuilder no = new StringBuilder(BOARDING_PASS_LENGTH);
        for (int i = 0; i < BOARDING_PASS_LENGTH; i++) {
            no.append(BOARDING_PASS_CHARS.charAt(random.nextInt(BOARDING_PASS_CHARS.length())));
        }
        return no.toString();
    }
}
