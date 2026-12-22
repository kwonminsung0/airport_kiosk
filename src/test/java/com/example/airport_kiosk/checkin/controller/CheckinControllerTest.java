package com.example.airport_kiosk.checkin.controller;

import static org.hamcrest.Matchers.nullValue;
import static org.mockito.ArgumentMatchers.anyLong;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.when;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.header;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import com.example.airport_kiosk.airportinfo.dto.FlightStatus;
import com.example.airport_kiosk.airportinfo.dto.FlightStatusResponse;
import com.example.airport_kiosk.checkin.dto.BoardingPassResponse;
import com.example.airport_kiosk.checkin.dto.ReservationLookupResponse;
import com.example.airport_kiosk.checkin.service.CheckinService;
import com.example.airport_kiosk.common.exception.BusinessException;
import com.example.airport_kiosk.common.exception.ErrorCode;
import java.time.LocalDateTime;
import java.time.LocalTime;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;
import org.junit.jupiter.params.provider.ValueSource;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.webmvc.test.autoconfigure.WebMvcTest;
import org.springframework.http.MediaType;
import org.springframework.test.context.bean.override.mockito.MockitoBean;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.ResultActions;

@WebMvcTest(CheckinController.class)
class CheckinControllerTest {

    private static final String PNR_MESSAGE = "예약번호는 영문·숫자 6자리로 입력해 주세요.";
    private static final String LAST_NAME_MESSAGE = "성은 영문으로 입력해 주세요.";
    private static final String SEAT_MESSAGE = "좌석을 선택해 주세요.";

    @Autowired
    private MockMvc mockMvc;

    @MockitoBean
    private CheckinService checkinService;

    @Test
    @DisplayName("예약 조회에 성공하면 200과 예약 정보를 응답한다")
    void returnsReservation() throws Exception {
        givenReservation();

        lookup("{\"pnr\":\"ABC123\",\"lastName\":\"KIM\"}")
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.pnr").value("ABC123"))
                .andExpect(jsonPath("$.firstName").value("MINSU"))
                .andExpect(jsonPath("$.flightNo").value("ZZ101"))
                .andExpect(jsonPath("$.depTime").value("2026-11-26T17:00:00"))
                .andExpect(jsonPath("$.checkedIn").value(false))
                .andExpect(jsonPath("$.boardingPassNo").value(nullValue()))
                .andExpect(jsonPath("$.flightStatus.status").value("NORMAL"))
                .andExpect(jsonPath("$.flightStatus.changedTime").value(nullValue()));
    }

    @Test
    @DisplayName("지연이면 200과 운항 상태 DELAYED, 변경 시각(HH:mm:ss)을 응답한다")
    void returnsDelayedFlightStatus() throws Exception {
        when(checkinService.lookupReservation(anyString(), anyString())).thenReturn(new ReservationLookupResponse(
                "ABC123", "KIM", "MINSU", 1L, "ZZ101", "GMP", "CJU", LocalDateTime.of(2026, 11, 26, 17, 0), "12",
                false, null, new FlightStatusResponse(FlightStatus.DELAYED, LocalTime.of(17, 30))));

        lookup("{\"pnr\":\"ABC123\",\"lastName\":\"KIM\"}")
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.flightStatus.status").value("DELAYED"))
                .andExpect(jsonPath("$.flightStatus.changedTime").value("17:30:00"));
    }

    @Test
    @DisplayName("이미 체크인한 예약을 조회하면 결항이어도 오류가 아니라 200과 체크인 여부·탑승권 번호·운항 상태를 응답한다")
    void returnsCheckedInReservation() throws Exception {
        when(checkinService.lookupReservation(anyString(), anyString())).thenReturn(new ReservationLookupResponse(
                "STU111", "YOON", "SEOYEON", 1L, "ZZ101", "ICN", "NRT", LocalDateTime.of(2026, 11, 26, 17, 0), "12",
                true, "H7KQ3XW2PA", new FlightStatusResponse(FlightStatus.CANCELLED, null)));

        lookup("{\"pnr\":\"STU111\",\"lastName\":\"YOON\"}")
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.checkedIn").value(true))
                .andExpect(jsonPath("$.boardingPassNo").value("H7KQ3XW2PA"))
                .andExpect(jsonPath("$.flightStatus.status").value("CANCELLED"));
    }

    @Test
    @DisplayName("예약번호는 앞뒤 공백을 지우고 대문자로, 성은 앞뒤 공백만 지워서 조회한다")
    void normalizesInput() throws Exception {
        givenReservation();

        lookup("{\"pnr\":\" abc123 \",\"lastName\":\" Kim \"}").andExpect(status().isOk());

        verify(checkinService).lookupReservation("ABC123", "Kim");
    }

    @ParameterizedTest
    @DisplayName("성에는 공백, 하이픈, 작은따옴표를 쓸 수 있다")
    @ValueSource(strings = {"O'NEIL", "VAN DER BERG", "KIM-LEE"})
    void allowsSpecialLastName(String lastName) throws Exception {
        givenReservation();

        lookup("{\"pnr\":\"ABC123\",\"lastName\":\"" + lastName + "\"}").andExpect(status().isOk());
    }

    @ParameterizedTest
    @DisplayName("예약번호 형식이 틀리면 400과 예약번호 안내를 응답한다")
    @ValueSource(strings = {"null", "\"\"", "\"   \"", "\"ABC12\"", "\"ABC1234\"", "\"ABC-12\"", "\"가나다123\""})
    void rejectsInvalidPnr(String pnr) throws Exception {
        lookup("{\"pnr\":" + pnr + ",\"lastName\":\"KIM\"}")
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.code").value("INVALID_INPUT"))
                .andExpect(jsonPath("$.message").value(PNR_MESSAGE));
        verifyNoInteractions(checkinService);
    }

    @ParameterizedTest
    @DisplayName("성의 형식이 틀리면 400과 성 안내를 응답한다")
    @ValueSource(strings = {"null", "\"\"", "\"   \"", "\"김\"", "\"KIM1\"", "\"-KIM\""})
    void rejectsInvalidLastName(String lastName) throws Exception {
        lookup("{\"pnr\":\"ABC123\",\"lastName\":" + lastName + "}")
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.code").value("INVALID_INPUT"))
                .andExpect(jsonPath("$.message").value(LAST_NAME_MESSAGE));
        verifyNoInteractions(checkinService);
    }

    @Test
    @DisplayName("성이 50자를 넘으면 400을 응답한다")
    void rejectsTooLongLastName() throws Exception {
        lookup("{\"pnr\":\"ABC123\",\"lastName\":\"" + "A".repeat(51) + "\"}").andExpect(status().isBadRequest());
    }

    @Test
    @DisplayName("예약번호와 성을 모두 보내지 않으면 두 안내를 함께 응답한다")
    void rejectsEmptyObject() throws Exception {
        lookup("{}")
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.message").value(LAST_NAME_MESSAGE + " " + PNR_MESSAGE));
    }

    @ParameterizedTest(name = "{0} → {1}")
    @DisplayName("서비스의 오류를 정해진 상태와 문구로 응답한다")
    @CsvSource({
            "RESERVATION_NOT_FOUND, 404",
            "CHECKIN_NOT_AVAILABLE, 422",
            "FLIGHT_CANCELLED, 422",
            "AIRLINE_ERROR, 502",
            "AIRLINE_TIMEOUT, 504"
    })
    void respondsWithServiceError(ErrorCode code, int expectedStatus) throws Exception {
        when(checkinService.lookupReservation(anyString(), anyString())).thenThrow(new BusinessException(code));

        lookup("{\"pnr\":\"ABC123\",\"lastName\":\"KIM\"}")
                .andExpect(status().is(expectedStatus))
                .andExpect(jsonPath("$.code").value(code.name()))
                .andExpect(jsonPath("$.message").value(code.getMessage()));
    }

    // ---- 체크인 확정 (POST /api/checkin) ----

    @Test
    @DisplayName("체크인에 성공하면 201과 탑승권, 운항 상태(지연·변경 시각)를 응답하고 예약번호는 담지 않는다")
    void checksIn() throws Exception {
        givenBoardingPass();

        checkin("{\"pnr\":\"ABC123\",\"lastName\":\"KIM\",\"seatId\":37}")
                .andExpect(status().isCreated())
                .andExpect(header().string("Content-Type", MediaType.APPLICATION_JSON_VALUE))
                .andExpect(jsonPath("$.boardingPassNo").value("K7QX2M9RTA"))
                .andExpect(jsonPath("$.lastName").value("KIM"))
                .andExpect(jsonPath("$.firstName").value("MINSU"))
                .andExpect(jsonPath("$.flightNo").value("ZZ101"))
                .andExpect(jsonPath("$.seatNo").value("7A"))
                .andExpect(jsonPath("$.gate").value("12"))
                .andExpect(jsonPath("$.boardingTime").value("2026-11-26T16:30:00"))
                .andExpect(jsonPath("$.flightStatus.status").value("DELAYED"))
                .andExpect(jsonPath("$.flightStatus.changedTime").value("17:30:00"))
                .andExpect(jsonPath("$.pnr").doesNotExist());
    }

    @Test
    @DisplayName("체크인 요청도 예약번호는 공백을 지우고 대문자로, 성은 공백만 지워서 처리한다")
    void normalizesCheckinInput() throws Exception {
        givenBoardingPass();

        checkin("{\"pnr\":\" abc123 \",\"lastName\":\" Kim \",\"seatId\":37}").andExpect(status().isCreated());

        verify(checkinService).checkin("ABC123", "Kim", 37L);
    }

    @ParameterizedTest
    @DisplayName("좌석을 보내지 않으면 400과 좌석 안내를 응답한다")
    @ValueSource(strings = {"", ",\"seatId\":null"})
    void rejectsMissingSeat(String seat) throws Exception {
        checkin("{\"pnr\":\"ABC123\",\"lastName\":\"KIM\"" + seat + "}")
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.code").value("INVALID_INPUT"))
                .andExpect(jsonPath("$.message").value(SEAT_MESSAGE));
        verifyNoInteractions(checkinService);
    }

    @Test
    @DisplayName("체크인 요청의 예약번호·성 형식도 조회와 같은 규칙으로 검증한다")
    void validatesCheckinPnrAndLastName() throws Exception {
        checkin("{\"pnr\":\"ABC12\",\"lastName\":\"김\",\"seatId\":37}")
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.message").value(LAST_NAME_MESSAGE + " " + PNR_MESSAGE));
        verifyNoInteractions(checkinService);
    }

    @Test
    @DisplayName("좌석 ID가 숫자가 아니면 400을 응답한다")
    void rejectsNonNumericSeat() throws Exception {
        checkin("{\"pnr\":\"ABC123\",\"lastName\":\"KIM\",\"seatId\":\"7A\"}")
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.code").value("INVALID_INPUT"));
        verifyNoInteractions(checkinService);
    }

    @ParameterizedTest(name = "{0} → {1}")
    @DisplayName("체크인 오류를 정해진 상태와 문구로 응답한다")
    @CsvSource({
            "RESERVATION_NOT_FOUND, 404",
            "SEAT_NOT_FOUND, 404",
            "ALREADY_CHECKED_IN, 409",
            "SEAT_ALREADY_TAKEN, 409",
            "CHECKIN_NOT_AVAILABLE, 422",
            "FLIGHT_CANCELLED, 422",
            "AIRLINE_ERROR, 502",
            "AIRLINE_TIMEOUT, 504"
    })
    void respondsWithCheckinError(ErrorCode code, int expectedStatus) throws Exception {
        when(checkinService.checkin(anyString(), anyString(), anyLong())).thenThrow(new BusinessException(code));

        checkin("{\"pnr\":\"ABC123\",\"lastName\":\"KIM\",\"seatId\":37}")
                .andExpect(status().is(expectedStatus))
                .andExpect(jsonPath("$.code").value(code.name()))
                .andExpect(jsonPath("$.message").value(code.getMessage()));
    }

    // ---- 탑승권 조회 (GET /api/checkin/boarding-passes/{boardingPassNo}) ----

    @Test
    @DisplayName("탑승권 조회에 성공하면 200과 탑승권을 응답하고 예약번호는 담지 않는다 (운항 상태는 null)")
    void returnsBoardingPass() throws Exception {
        when(checkinService.getBoardingPass("K7QX2M9RTA")).thenReturn(boardingPass());

        mockMvc.perform(get("/api/checkin/boarding-passes/K7QX2M9RTA"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.boardingPassNo").value("K7QX2M9RTA"))
                .andExpect(jsonPath("$.firstName").value("MINSU"))
                .andExpect(jsonPath("$.seatNo").value("7A"))
                .andExpect(jsonPath("$.boardingTime").value("2026-11-26T16:30:00"))
                .andExpect(jsonPath("$.flightStatus").value(nullValue()))
                .andExpect(jsonPath("$.pnr").doesNotExist());
    }

    @Test
    @DisplayName("없는 탑승권 번호면 404와 BOARDING_PASS_NOT_FOUND를 응답한다")
    void respondsBoardingPassNotFound() throws Exception {
        when(checkinService.getBoardingPass("NOSUCHPASS"))
                .thenThrow(new BusinessException(ErrorCode.BOARDING_PASS_NOT_FOUND));

        mockMvc.perform(get("/api/checkin/boarding-passes/NOSUCHPASS"))
                .andExpect(status().isNotFound())
                .andExpect(jsonPath("$.code").value("BOARDING_PASS_NOT_FOUND"))
                .andExpect(jsonPath("$.message").value(ErrorCode.BOARDING_PASS_NOT_FOUND.getMessage()));
    }

    private BoardingPassResponse boardingPass() {
        return new BoardingPassResponse("K7QX2M9RTA", "KIM", "MINSU", "ZZ101", "ICN", "NRT",
                LocalDateTime.of(2026, 11, 26, 17, 0), "7A", "12", LocalDateTime.of(2026, 11, 26, 16, 30), null);
    }

    private void givenBoardingPass() {
        when(checkinService.checkin(anyString(), anyString(), anyLong())).thenReturn(
                boardingPass().withFlightStatus(new FlightStatusResponse(FlightStatus.DELAYED, LocalTime.of(17, 30))));
    }

    private ResultActions checkin(String body) throws Exception {
        return mockMvc.perform(post("/api/checkin")
                .contentType(MediaType.APPLICATION_JSON)
                .content(body));
    }

    private void givenReservation() {
        when(checkinService.lookupReservation(anyString(), anyString())).thenReturn(new ReservationLookupResponse(
                "ABC123", "KIM", "MINSU", 1L, "ZZ101", "ICN", "NRT", LocalDateTime.of(2026, 11, 26, 17, 0), "12",
                false, null, new FlightStatusResponse(FlightStatus.NORMAL, null)));
    }

    private ResultActions lookup(String body) throws Exception {
        return mockMvc.perform(post("/api/checkin/reservations/lookup")
                .contentType(MediaType.APPLICATION_JSON)
                .content(body));
    }
}
