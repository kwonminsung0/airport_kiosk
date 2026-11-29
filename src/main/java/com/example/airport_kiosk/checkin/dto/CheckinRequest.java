package com.example.airport_kiosk.checkin.dto;

import static com.example.airport_kiosk.checkin.dto.ReservationLookupRequest.LAST_NAME_MESSAGE;
import static com.example.airport_kiosk.checkin.dto.ReservationLookupRequest.LAST_NAME_REGEXP;
import static com.example.airport_kiosk.checkin.dto.ReservationLookupRequest.PNR_MESSAGE;
import static com.example.airport_kiosk.checkin.dto.ReservationLookupRequest.PNR_REGEXP;

import com.fasterxml.jackson.annotation.JsonCreator;
import com.fasterxml.jackson.annotation.JsonProperty;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Pattern;
import java.util.Locale;
import lombok.Getter;

/**
 * 체크인 확정 요청. 예약번호·성은 예약 조회와 같은 규칙으로 정리하고 검증한다.
 * 화면이 저장해 둔 값(sessionStorage)을 믿지 않고, 서버가 이 값으로 항공사에 다시 확인한다
 */
@Getter
public class CheckinRequest {

    @NotBlank(message = PNR_MESSAGE)
    @Pattern(regexp = PNR_REGEXP, message = PNR_MESSAGE)
    private final String pnr;

    @NotBlank(message = LAST_NAME_MESSAGE)
    @Pattern(regexp = LAST_NAME_REGEXP, message = LAST_NAME_MESSAGE)
    private final String lastName;

    @NotNull(message = "좌석을 선택해 주세요.")
    private final Long seatId;

    @JsonCreator
    public CheckinRequest(@JsonProperty("pnr") String pnr, @JsonProperty("lastName") String lastName,
            @JsonProperty("seatId") Long seatId) {
        this.pnr = pnr == null ? null : pnr.trim().toUpperCase(Locale.ROOT);
        this.lastName = lastName == null ? null : lastName.trim();
        this.seatId = seatId;
    }
}
