package com.example.airport_kiosk.checkin.service;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyLong;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.when;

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
import com.example.airport_kiosk.checkin.service.impl.CheckinServiceImpl;
import com.example.airport_kiosk.checkin.vo.FlightVO;
import com.example.airport_kiosk.common.exception.BusinessException;
import com.example.airport_kiosk.common.exception.ErrorCode;
import java.time.Clock;
import java.time.Duration;
import java.time.LocalDateTime;
import java.time.LocalTime;
import java.time.ZoneId;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;
import org.junit.jupiter.params.provider.EnumSource;
import org.junit.jupiter.params.provider.ValueSource;
import org.mockito.ArgumentCaptor;

class CheckinServiceImplTest {

    private static final LocalDateTime NOW = LocalDateTime.of(2026, 11, 26, 12, 0, 0);
    private static final ZoneId SEOUL = ZoneId.of("Asia/Seoul");

    private final AirlineClient airlineClient = mock(AirlineClient.class);
    private final CheckinMapper checkinMapper = mock(CheckinMapper.class);
    private final CheckinCompletionService checkinCompletionService = mock(CheckinCompletionService.class);
    private final BoardingPassMapper boardingPassMapper = mock(BoardingPassMapper.class);
    private final KacFlightClient kacFlightClient = mock(KacFlightClient.class);
    private final SeatMapper seatMapper = mock(SeatMapper.class);
    private final CheckinService checkinService = createService(Duration.ofHours(24), Duration.ofHours(1));

    // 기본값: 항공편 1의 운항 편명은 KE1013, 운항 상태는 정상. 운항 상태를 다루는 테스트만 바꾼다
    @BeforeEach
    void setUp() {
        when(seatMapper.findFlightById(1L)).thenReturn(flight("KE1013"));
        when(kacFlightClient.findFlightStatus(anyString()))
                .thenReturn(new FlightStatusResponse(FlightStatus.NORMAL, null));
    }

    @Test
    @DisplayName("체크인할 수 있는 예약이면 예약과 항공편 정보를 돌려준다")
    void returnsReservation() {
        givenDepartureAt(NOW.plusHours(5));

        ReservationLookupResponse response = checkinService.lookupReservation("ABC123", "KIM");

        assertThat(response.getPnr()).isEqualTo("ABC123");
        assertThat(response.getLastName()).isEqualTo("KIM");
        assertThat(response.getFirstName()).isEqualTo("MINSU");
        assertThat(response.getFlightId()).isEqualTo(1L);
        assertThat(response.getFlightNo()).isEqualTo("ZZ101");
        assertThat(response.getDepAirport()).isEqualTo("ICN");
        assertThat(response.getArrAirport()).isEqualTo("NRT");
        assertThat(response.getDepTime()).isEqualTo(NOW.plusHours(5));
        assertThat(response.getGate()).isEqualTo("12");
        assertThat(response.isCheckedIn()).isFalse();
        assertThat(response.getBoardingPassNo()).isNull();
        // 조회는 탑승권 번호로 체크인 여부를 판단한다 (체크인 기록 수는 체크인 확정 때만 센다)
        verifyNoInteractions(checkinMapper);
    }

    @ParameterizedTest(name = "{0}")
    @DisplayName("[검사 순서] 항공사 확인이 맨 앞이다: 항공사 조회가 실패하면 그 오류를 전달하고 체크인 여부·운항 상태는 조회하지 않는다")
    @EnumSource(value = ErrorCode.class, names = {"RESERVATION_NOT_FOUND", "AIRLINE_ERROR", "AIRLINE_TIMEOUT"})
    void propagatesAirlineError(ErrorCode errorCode) {
        when(airlineClient.findReservation("ABC123", "KIM")).thenThrow(new BusinessException(errorCode));

        assertErrorCode(errorCode);
        verifyNoInteractions(checkinMapper, boardingPassMapper, seatMapper, kacFlightClient);
    }

    @Test
    @DisplayName("이미 체크인한 예약이면 오류 대신 checkedIn=true와 탑승권 번호를 예약 정보와 함께 돌려준다")
    void returnsBoardingPassNoWhenAlreadyCheckedIn() {
        givenDepartureAt(NOW.plusHours(5));
        when(boardingPassMapper.findBoardingPassNoByPnr("ABC123")).thenReturn("H7KQ3XW2PA");

        ReservationLookupResponse response = checkinService.lookupReservation("ABC123", "KIM");

        assertThat(response.isCheckedIn()).isTrue();
        assertThat(response.getBoardingPassNo()).isEqualTo("H7KQ3XW2PA");
        assertThat(response.getFlightNo()).isEqualTo("ZZ101");
        verifyNoInteractions(checkinMapper);
    }

    // 탑승권을 이미 받은 승객에게 "체크인 시간이 아닙니다"라고 안내하지 않는다
    @ParameterizedTest(name = "출발 {0}초 전")
    @DisplayName("체크인 시작 전이나 마감 뒤라도 이미 체크인한 예약이면 시간 확인 없이 탑승권 번호를 돌려준다")
    @ValueSource(longs = {24 * 3600 + 1, 1800, -3600})
    void skipsCheckinTimeWhenAlreadyCheckedIn(long secondsBeforeDeparture) {
        givenDepartureAt(NOW.plusSeconds(secondsBeforeDeparture));
        when(boardingPassMapper.findBoardingPassNoByPnr("ABC123")).thenReturn("H7KQ3XW2PA");

        ReservationLookupResponse response = checkinService.lookupReservation("ABC123", "KIM");

        assertThat(response.isCheckedIn()).isTrue();
        assertThat(response.getBoardingPassNo()).isEqualTo("H7KQ3XW2PA");
    }

    @ParameterizedTest(name = "출발 {0}초 전")
    @DisplayName("출발 24시간 전 정각부터 1시간 전 정각까지는 체크인할 수 있다")
    @ValueSource(longs = {24 * 3600, 24 * 3600 - 1, 3600 + 1, 3600})
    void allowsWithinCheckinTime(long secondsBeforeDeparture) {
        givenDepartureAt(NOW.plusSeconds(secondsBeforeDeparture));

        assertThat(checkinService.lookupReservation("ABC123", "KIM").getPnr()).isEqualTo("ABC123");
    }

    @ParameterizedTest(name = "출발 {0}초 전")
    @DisplayName("체크인 시간을 1초라도 벗어나면 CHECKIN_NOT_AVAILABLE이 발생한다")
    @ValueSource(longs = {24 * 3600 + 1, 3600 - 1, 0, -3600})
    void rejectsOutsideCheckinTime(long secondsBeforeDeparture) {
        givenDepartureAt(NOW.plusSeconds(secondsBeforeDeparture));

        assertErrorCode(ErrorCode.CHECKIN_NOT_AVAILABLE);
    }

    // 출발 시각을 "지금 + 시작 기준 + 2시간"으로 두면 시작 시각은 항상 오늘 14:00이다
    @ParameterizedTest(name = "{0} 전 ~ {1} 전 → {2}")
    @DisplayName("체크인 시작 전이면 시작 시각과 설정한 시간으로 안내한다")
    @CsvSource(delimiter = '|', value = {
            "PT24H | PT1H    | 아직 체크인 시작 전입니다. 11월 26일 14:00부터(출발 24시간 전) 체크인할 수 있습니다.",
            "PT48H | PT1H30M | 아직 체크인 시작 전입니다. 11월 26일 14:00부터(출발 48시간 전) 체크인할 수 있습니다.",
            "PT3H  | PT45M   | 아직 체크인 시작 전입니다. 11월 26일 14:00부터(출발 3시간 전) 체크인할 수 있습니다."
    })
    void createsNotOpenYetMessageFromSettings(Duration openBefore, Duration closeBefore, String expected) {
        givenDepartureAt(NOW.plus(openBefore).plusHours(2));

        assertMessage(createService(openBefore, closeBefore), expected);
    }

    @ParameterizedTest(name = "{0} 전 ~ {1} 전 → {2}")
    @DisplayName("체크인이 마감되었으면 설정한 마감 시간과 카운터 문의를 안내한다")
    @CsvSource(delimiter = '|', value = {
            "PT24H | PT1H    | 체크인이 마감되었습니다(출발 1시간 전 마감). 항공사 카운터로 문의해 주세요.",
            "PT48H | PT1H30M | 체크인이 마감되었습니다(출발 1시간 30분 전 마감). 항공사 카운터로 문의해 주세요.",
            "PT3H  | PT45M   | 체크인이 마감되었습니다(출발 45분 전 마감). 항공사 카운터로 문의해 주세요."
    })
    void createsClosedMessageFromSettings(Duration openBefore, Duration closeBefore, String expected) {
        givenDepartureAt(NOW.plusMinutes(30));

        assertMessage(createService(openBefore, closeBefore), expected);
    }

    @ParameterizedTest(name = "출발 {0}초 전 → {1}")
    @DisplayName("경계값: 시작 1초 전은 시작 전 안내, 마감 1초 뒤와 출발 후는 마감 안내")
    @CsvSource(delimiter = '|', value = {
            "86401 | 아직 체크인 시작 전입니다. 11월 26일 12:01부터(출발 24시간 전) 체크인할 수 있습니다.",
            "3599  | 체크인이 마감되었습니다(출발 1시간 전 마감). 항공사 카운터로 문의해 주세요.",
            "-3600 | 체크인이 마감되었습니다(출발 1시간 전 마감). 항공사 카운터로 문의해 주세요."
    })
    void selectsMessageAtBoundary(long secondsBeforeDeparture, String expected) {
        givenDepartureAt(NOW.plusSeconds(secondsBeforeDeparture));

        assertMessage(checkinService, expected);
    }

    // 내림으로 표시하면 안내한 시각에 와도 아직 열리기 전이라 거절된다
    @ParameterizedTest(name = "시작 시각 {0} → {1}")
    @DisplayName("시작 시각에 초가 있으면 분 단위로 올리고, 정각이면 그대로 안내한다")
    @CsvSource(delimiter = '|', value = {
            "2026-11-26T15:00:30 | 11월 26일 15:01",
            "2026-11-26T15:00:00 | 11월 26일 15:00"
    })
    void roundsUpOpeningTimeToMinute(LocalDateTime opensAt, String expectedTime) {
        givenDepartureAt(opensAt.plusHours(24));

        assertMessage(checkinService,
                "아직 체크인 시작 전입니다. " + expectedTime + "부터(출발 24시간 전) 체크인할 수 있습니다.");
    }

    // ---- 예약 조회의 운항 상태 (검사 순서: ① 항공사 → ② 이미 체크인 → ③ 체크인 가능 시간 → ④ 운항 상태) ----

    @Test
    @DisplayName("운항 상태는 FLIGHT의 운항 편명으로 조회해 응답에 담는다")
    void looksUpFlightStatusByOpsFlightNo() {
        givenDepartureAt(NOW.plusHours(5));

        ReservationLookupResponse response = checkinService.lookupReservation("ABC123", "KIM");

        verify(kacFlightClient).findFlightStatus("KE1013");
        assertThat(response.getFlightStatus().getStatus()).isEqualTo(FlightStatus.NORMAL);
        assertThat(response.getFlightStatus().getChangedTime()).isNull();
    }

    @Test
    @DisplayName("지연이면 체크인할 수 있게 응답하고 변경 시각을 담는다")
    void returnsChangedTimeWhenDelayed() {
        givenDepartureAt(NOW.plusHours(5));
        givenFlightStatus(FlightStatus.DELAYED, LocalTime.of(17, 30));

        ReservationLookupResponse response = checkinService.lookupReservation("ABC123", "KIM");

        assertThat(response.isCheckedIn()).isFalse();
        assertThat(response.getFlightStatus().getStatus()).isEqualTo(FlightStatus.DELAYED);
        assertThat(response.getFlightStatus().getChangedTime()).isEqualTo(LocalTime.of(17, 30));
    }

    @Test
    @DisplayName("지연인데 변경 시각이 아직 없으면 변경 시각 없이(null) 체크인할 수 있게 응답한다")
    void allowsDelayedWithoutChangedTime() {
        givenDepartureAt(NOW.plusHours(5));
        givenFlightStatus(FlightStatus.DELAYED, null);

        ReservationLookupResponse response = checkinService.lookupReservation("ABC123", "KIM");

        assertThat(response.getFlightStatus().getStatus()).isEqualTo(FlightStatus.DELAYED);
        assertThat(response.getFlightStatus().getChangedTime()).isNull();
    }

    @Test
    @DisplayName("운항 상태를 확인할 수 없으면(UNKNOWN) 오류 없이 체크인할 수 있게 응답한다")
    void allowsUnknownFlightStatus() {
        givenDepartureAt(NOW.plusHours(5));
        givenFlightStatus(FlightStatus.UNKNOWN, null);

        ReservationLookupResponse response = checkinService.lookupReservation("ABC123", "KIM");

        assertThat(response.getFlightStatus().getStatus()).isEqualTo(FlightStatus.UNKNOWN);
    }

    @Test
    @DisplayName("[검사 순서] ④ 체크인 가능 시간 안에서 결항이면 FLIGHT_CANCELLED와 카운터 문의 안내가 발생한다")
    void rejectsCancelledFlight() {
        givenDepartureAt(NOW.plusHours(5));
        givenFlightStatus(FlightStatus.CANCELLED, null);

        assertThatThrownBy(() -> checkinService.lookupReservation("ABC123", "KIM"))
                .isInstanceOfSatisfying(BusinessException.class, e -> {
                    assertThat(e.getErrorCode()).isEqualTo(ErrorCode.FLIGHT_CANCELLED);
                    assertThat(e.getMessage()).isEqualTo("결항된 항공편입니다. 항공사 카운터로 문의해 주세요.");
                });
    }

    // 탑승권을 이미 받은 승객에게도 결항을 알리되, 이미 체크인은 오류가 아니라 상태이므로 결항도 상태로 담는다
    @ParameterizedTest(name = "출발 {0}초 전")
    @DisplayName("[검사 순서] ② 이미 체크인이 ④ 운항 상태보다 먼저다: 결항이어도(시간 밖이어도) 200과 탑승권 번호, CANCELLED 상태를 돌려준다")
    @ValueSource(longs = {5 * 3600, 24 * 3600 + 1, 1800})
    void returnsCancelledStatusWhenAlreadyCheckedIn(long secondsBeforeDeparture) {
        givenDepartureAt(NOW.plusSeconds(secondsBeforeDeparture));
        when(boardingPassMapper.findBoardingPassNoByPnr("ABC123")).thenReturn("H7KQ3XW2PA");
        givenFlightStatus(FlightStatus.CANCELLED, null);

        ReservationLookupResponse response = checkinService.lookupReservation("ABC123", "KIM");

        assertThat(response.isCheckedIn()).isTrue();
        assertThat(response.getBoardingPassNo()).isEqualTo("H7KQ3XW2PA");
        assertThat(response.getFlightStatus().getStatus()).isEqualTo(FlightStatus.CANCELLED);
    }

    // 공항공사 API는 오늘 같은 편명의 상태만 준다. 시간 밖 예약에서 먼저 보면 다른 날 승객을 결항으로 막을 수 있다
    @ParameterizedTest(name = "출발 {0}초 전")
    @DisplayName("[검사 순서] ③ 체크인 가능 시간이 ④ 운항 상태보다 먼저다: 시간 밖이면 공항공사를 부르지 않고 CHECKIN_NOT_AVAILABLE")
    @ValueSource(longs = {24 * 3600 + 1, 3600 - 1})
    void checksCheckinTimeBeforeFlightStatus(long secondsBeforeDeparture) {
        givenDepartureAt(NOW.plusSeconds(secondsBeforeDeparture));
        givenFlightStatus(FlightStatus.CANCELLED, null);

        assertErrorCode(ErrorCode.CHECKIN_NOT_AVAILABLE);
        verifyNoInteractions(kacFlightClient);
    }

    // 운항 편명이 없을 때 호출하지 않고 UNKNOWN을 돌려주는 것은 KacFlightClient의 일이다 (KacFlightClientTest)
    @Test
    @DisplayName("항공편에 운항 편명이 없으면 운항 편명 없이(null) 운항 상태를 조회한다")
    void passesNullWhenOpsFlightNoMissing() {
        givenDepartureAt(NOW.plusHours(5));
        when(seatMapper.findFlightById(1L)).thenReturn(flight(null));
        when(kacFlightClient.findFlightStatus(null)).thenReturn(FlightStatusResponse.unknown());

        ReservationLookupResponse response = checkinService.lookupReservation("ABC123", "KIM");

        verify(kacFlightClient).findFlightStatus(null);
        assertThat(response.getFlightStatus().getStatus()).isEqualTo(FlightStatus.UNKNOWN);
    }

    @Test
    @DisplayName("항공사가 준 항공편이 FLIGHT에 없으면 운항 편명 없이(null) 운항 상태를 조회하고 조회는 성공한다")
    void passesNullWhenFlightMissing() {
        givenDepartureAt(NOW.plusHours(5));
        when(seatMapper.findFlightById(1L)).thenReturn(null);
        when(kacFlightClient.findFlightStatus(null)).thenReturn(FlightStatusResponse.unknown());

        ReservationLookupResponse response = checkinService.lookupReservation("ABC123", "KIM");

        verify(kacFlightClient).findFlightStatus(null);
        verify(kacFlightClient, never()).findFlightStatus(anyString());
        assertThat(response.getFlightStatus().getStatus()).isEqualTo(FlightStatus.UNKNOWN);
    }

    // ---- 체크인 확정 (POST /api/checkin) ----
    // 검사 순서: ① 항공사 → ② 이미 체크인(409, 공항공사 호출 안 함) → ③ 체크인 가능 시간 → ④ 운항 상태(결항 422) → 트랜잭션

    @Test
    @DisplayName("체크인하면 항공사에서 다시 확인한 예약으로 트랜잭션을 실행하고 발급한 탑승권에 운항 상태를 담아 돌려준다")
    void checksInWithReservationFromAirline() {
        givenDepartureAt(NOW.plusHours(5));
        givenIssuedBoardingPass();

        BoardingPassResponse response = checkinService.checkin("ABC123", "KIM", 37L);

        assertThat(response.getBoardingPassNo()).isEqualTo("K7QX2M9RTA");
        assertThat(response.getSeatNo()).isEqualTo("7A");
        assertThat(response.getBoardingTime()).isEqualTo(NOW.plusHours(5).minusMinutes(30));
        assertThat(response.getFlightStatus().getStatus()).isEqualTo(FlightStatus.NORMAL);
        verify(kacFlightClient).findFlightStatus("KE1013");
        // 화면이 보낸 값이 아니라 항공사가 돌려준 예약(항공편 ID 포함)으로 배정한다
        ArgumentCaptor<AirlineReservation> captor = ArgumentCaptor.forClass(AirlineReservation.class);
        verify(checkinCompletionService).complete(captor.capture(), eq(37L));
        assertThat(captor.getValue().getFlightId()).isEqualTo(1L);
        assertThat(captor.getValue().getFirstName()).isEqualTo("MINSU");
    }

    @Test
    @DisplayName("체크인할 때 지연이면 체크인하고 응답에 변경 시각을 담는다")
    void checkinReturnsChangedTimeWhenDelayed() {
        givenDepartureAt(NOW.plusHours(5));
        givenIssuedBoardingPass();
        givenFlightStatus(FlightStatus.DELAYED, LocalTime.of(17, 30));

        BoardingPassResponse response = checkinService.checkin("ABC123", "KIM", 37L);

        assertThat(response.getBoardingPassNo()).isEqualTo("K7QX2M9RTA");
        assertThat(response.getFlightStatus().getStatus()).isEqualTo(FlightStatus.DELAYED);
        assertThat(response.getFlightStatus().getChangedTime()).isEqualTo(LocalTime.of(17, 30));
    }

    @Test
    @DisplayName("체크인할 때 운항 상태를 확인할 수 없어도(UNKNOWN) 체크인한다")
    void checkinContinuesWhenFlightStatusUnknown() {
        givenDepartureAt(NOW.plusHours(5));
        givenIssuedBoardingPass();
        givenFlightStatus(FlightStatus.UNKNOWN, null);

        BoardingPassResponse response = checkinService.checkin("ABC123", "KIM", 37L);

        assertThat(response.getBoardingPassNo()).isEqualTo("K7QX2M9RTA");
        assertThat(response.getFlightStatus().getStatus()).isEqualTo(FlightStatus.UNKNOWN);
    }

    @ParameterizedTest(name = "{0}")
    @DisplayName("[검사 순서] 확정 ① 항공사 확인이 맨 앞이다: 항공사 재확인이 실패하면 그 오류를 전달하고 공항공사·트랜잭션은 부르지 않는다")
    @EnumSource(value = ErrorCode.class, names = {"RESERVATION_NOT_FOUND", "AIRLINE_ERROR", "AIRLINE_TIMEOUT"})
    void checkinPropagatesAirlineError(ErrorCode errorCode) {
        when(airlineClient.findReservation("ABC123", "KIM")).thenThrow(new BusinessException(errorCode));

        assertCheckinErrorCode(errorCode);
        verifyNoInteractions(checkinMapper, kacFlightClient, checkinCompletionService);
    }

    @Test
    @DisplayName("[검사 순서] 확정 ② 이미 체크인이 ④ 운항 상태보다 먼저다: 결항이어도 409 ALREADY_CHECKED_IN이고 공항공사·트랜잭션은 부르지 않는다")
    void checkinRejectsAlreadyCheckedIn() {
        givenDepartureAt(NOW.plusHours(5));
        when(checkinMapper.countByPnr("ABC123")).thenReturn(1);
        givenFlightStatus(FlightStatus.CANCELLED, null);

        assertCheckinErrorCode(ErrorCode.ALREADY_CHECKED_IN);
        verifyNoInteractions(kacFlightClient, checkinCompletionService);
    }

    @Test
    @DisplayName("[검사 순서] 확정 ② 이미 체크인이 ③ 체크인 가능 시간보다 먼저다: 마감 뒤라도 체크인 여부를 먼저 알린다")
    void checkinChecksAlreadyCheckedInBeforeTime() {
        givenDepartureAt(NOW.plusMinutes(30));
        when(checkinMapper.countByPnr("ABC123")).thenReturn(1);

        assertCheckinErrorCode(ErrorCode.ALREADY_CHECKED_IN);
    }

    // 조회 화면을 지난 뒤 오래 머물면 그 사이 마감될 수 있어, 체크인할 때 같은 Clock으로 다시 확인한다
    @ParameterizedTest(name = "출발 {0}초 전")
    @DisplayName("[검사 순서] 확정 ③ 체크인 가능 시간이 ④ 운항 상태보다 먼저다: 시간 밖이면 결항이어도 CHECKIN_NOT_AVAILABLE이고 공항공사·트랜잭션은 부르지 않는다")
    @ValueSource(longs = {24 * 3600 + 1, 3600 - 1})
    void checkinRejectsOutsideCheckinTime(long secondsBeforeDeparture) {
        givenDepartureAt(NOW.plusSeconds(secondsBeforeDeparture));
        givenFlightStatus(FlightStatus.CANCELLED, null);

        assertCheckinErrorCode(ErrorCode.CHECKIN_NOT_AVAILABLE);
        verifyNoInteractions(kacFlightClient, checkinCompletionService);
    }

    // 화면에서 막아도 확정 요청을 직접 보내면 우회할 수 있어 서버가 한 번 더 막는다 (F-2)
    @Test
    @DisplayName("[검사 순서] 확정 ④ 체크인 가능 시간 안에서 결항이면 FLIGHT_CANCELLED이고 트랜잭션을 시작하지 않는다")
    void checkinRejectsCancelledFlight() {
        givenDepartureAt(NOW.plusHours(5));
        givenFlightStatus(FlightStatus.CANCELLED, null);

        assertCheckinErrorCode(ErrorCode.FLIGHT_CANCELLED);
        verifyNoInteractions(checkinCompletionService);
    }

    @ParameterizedTest(name = "{0}")
    @DisplayName("체크인 트랜잭션의 오류(좌석 없음, 이미 배정, 동시 체크인)를 그대로 전달한다")
    @EnumSource(value = ErrorCode.class, names = {"SEAT_NOT_FOUND", "SEAT_ALREADY_TAKEN", "ALREADY_CHECKED_IN"})
    void checkinPropagatesCompletionError(ErrorCode errorCode) {
        givenDepartureAt(NOW.plusHours(5));
        when(checkinCompletionService.complete(any(), anyLong())).thenThrow(new BusinessException(errorCode));

        assertCheckinErrorCode(errorCode);
    }

    // ---- 탑승권 조회 (GET /api/checkin/boarding-passes/{boardingPassNo}) ----

    @Test
    @DisplayName("탑승권 번호로 탑승권을 조회하고, 공항공사는 부르지 않는다 (운항 상태는 null)")
    void returnsBoardingPass() {
        BoardingPassResponse pass = boardingPass();
        when(boardingPassMapper.findByBoardingPassNo("K7QX2M9RTA")).thenReturn(pass);

        BoardingPassResponse response = checkinService.getBoardingPass("K7QX2M9RTA");

        assertThat(response).isSameAs(pass);
        assertThat(response.getFlightStatus()).isNull();
        verifyNoInteractions(kacFlightClient);
    }

    @Test
    @DisplayName("없는 탑승권 번호면 BOARDING_PASS_NOT_FOUND가 발생한다")
    void throwsBoardingPassNotFound() {
        assertThatThrownBy(() -> checkinService.getBoardingPass("NOSUCHPASS"))
                .isInstanceOfSatisfying(BusinessException.class,
                        e -> assertThat(e.getErrorCode()).isEqualTo(ErrorCode.BOARDING_PASS_NOT_FOUND));
    }

    private void assertCheckinErrorCode(ErrorCode expected) {
        assertThatThrownBy(() -> checkinService.checkin("ABC123", "KIM", 37L))
                .isInstanceOfSatisfying(BusinessException.class,
                        e -> assertThat(e.getErrorCode()).isEqualTo(expected));
    }

    private CheckinService createService(Duration openBefore, Duration closeBefore) {
        return new CheckinServiceImpl(airlineClient, kacFlightClient, checkinMapper, checkinCompletionService,
                boardingPassMapper, seatMapper, Clock.fixed(NOW.atZone(SEOUL).toInstant(), SEOUL), openBefore, closeBefore);
    }

    private void givenDepartureAt(LocalDateTime depTime) {
        when(airlineClient.findReservation("ABC123", "KIM")).thenReturn(new AirlineReservation(
                "ABC123", "KIM", "MINSU", 23, 1L, "ZZ101", "ICN", "NRT", depTime, "12"));
    }

    // 매퍼가 채운 탑승권 (운항 상태 없음)
    private BoardingPassResponse boardingPass() {
        return new BoardingPassResponse("K7QX2M9RTA", "KIM", "MINSU", "ZZ101", "GMP", "CJU",
                NOW.plusHours(5), "7A", "12", NOW.plusHours(5).minusMinutes(30), null);
    }

    private void givenIssuedBoardingPass() {
        when(checkinCompletionService.complete(any(), anyLong())).thenReturn("K7QX2M9RTA");
        when(boardingPassMapper.findByBoardingPassNo("K7QX2M9RTA")).thenReturn(boardingPass());
    }

    private FlightVO flight(String opsFlightNo) {
        return new FlightVO(1L, "ZZ101", opsFlightNo, "GMP", "CJU", NOW.plusHours(5), "12", 10, 6);
    }

    private void givenFlightStatus(FlightStatus status, LocalTime changedTime) {
        when(kacFlightClient.findFlightStatus(anyString())).thenReturn(new FlightStatusResponse(status, changedTime));
    }

    private void assertMessage(CheckinService service, String expected) {
        assertThatThrownBy(() -> service.lookupReservation("ABC123", "KIM"))
                .isInstanceOfSatisfying(BusinessException.class, e -> {
                    assertThat(e.getErrorCode()).isEqualTo(ErrorCode.CHECKIN_NOT_AVAILABLE);
                    assertThat(e.getMessage()).isEqualTo(expected);
                });
    }

    private void assertErrorCode(ErrorCode expected) {
        assertThatThrownBy(() -> checkinService.lookupReservation("ABC123", "KIM"))
                .isInstanceOfSatisfying(BusinessException.class,
                        e -> assertThat(e.getErrorCode()).isEqualTo(expected));
    }
}
