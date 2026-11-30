package com.example.airport_kiosk.checkin.service.impl;

import com.example.airport_kiosk.airline.client.AirlineClient;
import com.example.airport_kiosk.airline.client.AirlineReservation;
import com.example.airport_kiosk.checkin.dto.BoardingPassResponse;
import com.example.airport_kiosk.checkin.dto.ReservationLookupResponse;
import com.example.airport_kiosk.checkin.mapper.BoardingPassMapper;
import com.example.airport_kiosk.checkin.mapper.CheckinMapper;
import com.example.airport_kiosk.checkin.service.CheckinCompletionService;
import com.example.airport_kiosk.checkin.service.CheckinService;
import com.example.airport_kiosk.common.exception.BusinessException;
import com.example.airport_kiosk.common.exception.ErrorCode;
import java.time.Clock;
import java.time.Duration;
import java.time.LocalDateTime;
import java.time.format.DateTimeFormatter;
import java.time.temporal.ChronoUnit;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.stereotype.Service;

/** 체크인 업무의 순서를 정한다. 항공사 호출이 있어 트랜잭션을 걸지 않는다 (트랜잭션은 CheckinCompletionService) */
@Service
public class CheckinServiceImpl implements CheckinService {

    private static final DateTimeFormatter OPENS_AT_FORMAT = DateTimeFormatter.ofPattern("M월 d일 HH:mm");

    private final AirlineClient airlineClient;
    private final CheckinMapper checkinMapper;
    private final CheckinCompletionService checkinCompletionService;
    private final BoardingPassMapper boardingPassMapper;
    private final Clock clock;
    private final Duration openBefore;
    private final Duration closeBefore;

    public CheckinServiceImpl(
            AirlineClient airlineClient,
            CheckinMapper checkinMapper,
            CheckinCompletionService checkinCompletionService,
            BoardingPassMapper boardingPassMapper,
            Clock clock,
            @Value("${checkin.open-before}") Duration openBefore,
            @Value("${checkin.close-before}") Duration closeBefore) {
        this.airlineClient = airlineClient;
        this.checkinMapper = checkinMapper;
        this.checkinCompletionService = checkinCompletionService;
        this.boardingPassMapper = boardingPassMapper;
        this.clock = clock;
        this.openBefore = openBefore;
        this.closeBefore = closeBefore;
    }

    // 확인 순서: 항공사에서 예약번호·성 확인 → 이미 체크인했는지 → 체크인 가능 시간
    // 이미 체크인했으면 오류가 아니라 상태로 보고 탑승권 번호를 돌려준다. 시간은 확인하지 않는다
    // (탑승권을 이미 받은 승객에게 "체크인 시간이 아닙니다"라고 안내하면 체크인이 안 된 줄 알 수 있다)
    @Override
    public ReservationLookupResponse lookupReservation(String pnr, String lastName) {
        AirlineReservation reservation = airlineClient.findReservation(pnr, lastName);
        String boardingPassNo = boardingPassMapper.findBoardingPassNoByPnr(pnr);
        if (boardingPassNo != null) {
            return ReservationLookupResponse.from(reservation, boardingPassNo);
        }
        validateCheckinTime(reservation.getDepTime());
        return ReservationLookupResponse.from(reservation, null);
    }

    // 조회 화면을 지난 뒤 시간이 흘렀거나 다른 곳에서 체크인했을 수 있어, 조회와 같은 확인을 다시 한다
    // 항공사 호출을 트랜잭션 밖에서 끝낸 뒤 트랜잭션(다른 빈)을 부른다. 같은 클래스의 메서드면 트랜잭션이 걸리지 않는다
    @Override
    public BoardingPassResponse checkin(String pnr, String lastName, Long seatId) {
        AirlineReservation reservation = findCheckinableReservation(pnr, lastName);
        String boardingPassNo = checkinCompletionService.complete(reservation, seatId);
        return getBoardingPass(boardingPassNo);
    }

    @Override
    public BoardingPassResponse getBoardingPass(String boardingPassNo) {
        BoardingPassResponse boardingPass = boardingPassMapper.findByBoardingPassNo(boardingPassNo);
        if (boardingPass == null) {
            throw new BusinessException(ErrorCode.BOARDING_PASS_NOT_FOUND);
        }
        return boardingPass;
    }

    // 체크인 확정 때의 확인 순서: 항공사에서 예약번호·성 확인 → 이미 체크인했는지(409) → 체크인 가능 시간
    // 성까지 맞아야 체크인 상태를 알려 주고(예약번호만으로 상태가 드러나지 않게, 조회도 같다),
    // 이미 체크인한 승객에게는 시간 안내보다 체크인 여부를 먼저 알린다
    private AirlineReservation findCheckinableReservation(String pnr, String lastName) {
        AirlineReservation reservation = airlineClient.findReservation(pnr, lastName);
        if (checkinMapper.countByPnr(pnr) > 0) {
            throw new BusinessException(ErrorCode.ALREADY_CHECKED_IN);
        }
        validateCheckinTime(reservation.getDepTime());
        return reservation;
    }

    // 시작 시각과 마감 시각 정각은 체크인할 수 있다
    // 오류 코드는 하나로 두고, 승객이 다음에 할 일을 알 수 있게 시작 전과 마감 후의 문구를 나눈다
    private void validateCheckinTime(LocalDateTime depTime) {
        LocalDateTime now = LocalDateTime.now(clock);
        LocalDateTime opensAt = depTime.minus(openBefore);
        LocalDateTime closesAt = depTime.minus(closeBefore);
        if (now.isBefore(opensAt)) {
            throw new BusinessException(ErrorCode.CHECKIN_NOT_AVAILABLE, notOpenYetMessage(opensAt));
        }
        if (now.isAfter(closesAt)) {
            throw new BusinessException(ErrorCode.CHECKIN_NOT_AVAILABLE, closedMessage());
        }
    }

    // 설정값으로 문구를 만들어, 설정을 바꾸면 안내도 함께 바뀌게 한다
    private String notOpenYetMessage(LocalDateTime opensAt) {
        return "아직 체크인 시작 전입니다. " + OPENS_AT_FORMAT.format(roundUpToMinute(opensAt))
                + "부터(출발 " + toKorean(openBefore) + " 전) 체크인할 수 있습니다.";
    }

    private String closedMessage() {
        return "체크인이 마감되었습니다(출발 " + toKorean(closeBefore) + " 전 마감). 항공사 카운터로 문의해 주세요.";
    }

    // 15:00:30 → 15:01, 15:00:00 → 15:00 (내림으로 표시하면 안내한 시각에 와도 아직 열리기 전이다)
    private LocalDateTime roundUpToMinute(LocalDateTime time) {
        LocalDateTime truncated = time.truncatedTo(ChronoUnit.MINUTES);
        return truncated.equals(time) ? time : truncated.plusMinutes(1);
    }

    // 24h → "24시간", 90m → "1시간 30분", 45m → "45분"
    private String toKorean(Duration duration) {
        long hours = duration.toHours();
        int minutes = duration.toMinutesPart();
        if (hours == 0) {
            return minutes + "분";
        }
        if (minutes == 0) {
            return hours + "시간";
        }
        return hours + "시간 " + minutes + "분";
    }
}
