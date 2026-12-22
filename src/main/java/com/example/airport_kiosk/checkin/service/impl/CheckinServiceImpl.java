package com.example.airport_kiosk.checkin.service.impl;

import com.example.airport_kiosk.airline.client.AirlineClient;
import com.example.airport_kiosk.airline.client.AirlineReservation;
import com.example.airport_kiosk.airportinfo.client.KacFlightClient;
import com.example.airport_kiosk.airportinfo.dto.FlightStatus;
import com.example.airport_kiosk.airportinfo.dto.FlightStatusResponse;
import com.example.airport_kiosk.checkin.dto.BoardingPassResponse;
import com.example.airport_kiosk.checkin.dto.ReservationLookupResponse;
import com.example.airport_kiosk.checkin.mapper.BoardingPassMapper;
import com.example.airport_kiosk.checkin.mapper.CheckinMapper;
import com.example.airport_kiosk.checkin.mapper.SeatMapper;
import com.example.airport_kiosk.checkin.service.CheckinCompletionService;
import com.example.airport_kiosk.checkin.service.CheckinService;
import com.example.airport_kiosk.checkin.vo.FlightVO;
import com.example.airport_kiosk.common.exception.BusinessException;
import com.example.airport_kiosk.common.exception.ErrorCode;
import java.time.Clock;
import java.time.Duration;
import java.time.LocalDateTime;
import java.time.format.DateTimeFormatter;
import java.time.temporal.ChronoUnit;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.stereotype.Service;

/**
 * 체크인 업무의 순서를 정한다. 항공사·공항공사 호출이 있어 트랜잭션을 걸지 않는다 (트랜잭션은 CheckinCompletionService).
 * 외부 응답을 기다리는 동안 DB 연결을 잡고 있지 않기 위해서다
 */
@Service
public class CheckinServiceImpl implements CheckinService {

    private static final DateTimeFormatter OPENS_AT_FORMAT = DateTimeFormatter.ofPattern("M월 d일 HH:mm");

    private final AirlineClient airlineClient;
    private final KacFlightClient kacFlightClient;
    private final CheckinMapper checkinMapper;
    private final CheckinCompletionService checkinCompletionService;
    private final BoardingPassMapper boardingPassMapper;
    private final SeatMapper seatMapper;
    private final Clock clock;
    private final Duration openBefore;
    private final Duration closeBefore;

    public CheckinServiceImpl(
            AirlineClient airlineClient,
            KacFlightClient kacFlightClient,
            CheckinMapper checkinMapper,
            CheckinCompletionService checkinCompletionService,
            BoardingPassMapper boardingPassMapper,
            SeatMapper seatMapper,
            Clock clock,
            @Value("${checkin.open-before}") Duration openBefore,
            @Value("${checkin.close-before}") Duration closeBefore) {
        this.airlineClient = airlineClient;
        this.kacFlightClient = kacFlightClient;
        this.checkinMapper = checkinMapper;
        this.checkinCompletionService = checkinCompletionService;
        this.boardingPassMapper = boardingPassMapper;
        this.seatMapper = seatMapper;
        this.clock = clock;
        this.openBefore = openBefore;
        this.closeBefore = closeBefore;
    }

    // 확인 순서: ① 항공사에서 예약번호·성 확인 → ② 이미 체크인했는지 → ③ 체크인 가능 시간 → ④ 운항 상태
    // ② 이미 체크인했으면 오류가 아니라 상태로 보고 탑승권 번호와 운항 상태를 돌려준다. 시간은 확인하지 않는다
    //   (탑승권을 이미 받은 승객에게 "체크인 시간이 아닙니다"라고 안내하면 체크인이 안 된 줄 알 수 있다).
    //   결항이어도 오류로 막지 않고 상태(CANCELLED)로 알린다
    // ④ 운항 상태를 시간보다 뒤에 보는 이유: 공항공사 API는 날짜를 지정할 수 없어 오늘 같은 편명의 상태만 준다.
    //   시간 밖(특히 시작 전) 예약에서 먼저 보면 오늘의 결항으로 다른 날 승객을 막을 수 있다
    @Override
    public ReservationLookupResponse lookupReservation(String pnr, String lastName) {
        AirlineReservation reservation = airlineClient.findReservation(pnr, lastName);
        String boardingPassNo = boardingPassMapper.findBoardingPassNoByPnr(pnr);
        if (boardingPassNo != null) {
            return ReservationLookupResponse.from(reservation, boardingPassNo,
                    findFlightStatus(reservation.getFlightId()));
        }
        validateCheckinTime(reservation.getDepTime());
        FlightStatusResponse flightStatus = findFlightStatus(reservation.getFlightId());
        rejectIfCancelled(flightStatus);
        return ReservationLookupResponse.from(reservation, null, flightStatus);
    }

    // 조회 화면을 지난 뒤 시간이 흘렀거나, 다른 곳에서 체크인했거나, 결항됐을 수 있어 조회와 같은 확인을 다시 한다
    // (화면만 막고 서버가 막지 않으면 확정 요청을 직접 보내 우회할 수 있다)
    // 확인 순서: ① 항공사 → ② 이미 체크인(409, 공항공사는 부르지 않음) → ③ 체크인 가능 시간 → ④ 운항 상태(결항 422)
    // 항공사·공항공사 호출을 트랜잭션 밖에서 모두 끝낸 뒤 트랜잭션(다른 빈)을 부른다. 같은 클래스의 메서드면 트랜잭션이 걸리지 않는다
    @Override
    public BoardingPassResponse checkin(String pnr, String lastName, Long seatId) {
        AirlineReservation reservation = findCheckinableReservation(pnr, lastName);
        FlightStatusResponse flightStatus = findFlightStatus(reservation.getFlightId());
        rejectIfCancelled(flightStatus);
        String boardingPassNo = checkinCompletionService.complete(reservation, seatId);
        return getBoardingPass(boardingPassNo).withFlightStatus(flightStatus);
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

    // 운항 편명은 공용 FLIGHT 테이블에서 읽는다 (항공사 예약 응답에는 없다).
    // 연계 실패·운항 편명 없음은 KacFlightClient가 UNKNOWN으로 돌려주므로 여기서는 예외가 나지 않는다
    private FlightStatusResponse findFlightStatus(Long flightId) {
        FlightVO flight = seatMapper.findFlightById(flightId);
        // 항공사가 준 항공편이 FLIGHT에 없으면 운항 편명을 모르는 것과 같게 본다 (UNKNOWN, 체크인은 계속)
        String opsFlightNo = flight == null ? null : flight.getOpsFlightNo();
        return kacFlightClient.findFlightStatus(opsFlightNo);
    }

    // 결항만 막는다. 지연은 안내만 하고, 확인 불가(UNKNOWN)는 부가 정보가 없을 뿐이라 체크인을 계속한다
    private void rejectIfCancelled(FlightStatusResponse flightStatus) {
        if (flightStatus.getStatus() == FlightStatus.CANCELLED) {
            throw new BusinessException(ErrorCode.FLIGHT_CANCELLED);
        }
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
