package com.example.airport_kiosk.bagdrop.dto;

import static com.example.airport_kiosk.bagdrop.dto.BoardingPassVerifyRequest.BOARDING_PASS_NO_MESSAGE;
import static com.example.airport_kiosk.bagdrop.dto.BoardingPassVerifyRequest.BOARDING_PASS_NO_REGEXP;

import com.fasterxml.jackson.annotation.JsonCreator;
import com.fasterxml.jackson.annotation.JsonProperty;
import jakarta.validation.constraints.DecimalMin;
import jakarta.validation.constraints.Digits;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Pattern;
import java.math.BigDecimal;
import java.util.Locale;
import lombok.Getter;

/** 수하물 등록 요청 (저울 대신 무게 입력). 생성자에서 탑승권 번호를 정리한 뒤 형식을 검증한다 */
@Getter
public class BaggageRegisterRequest {

    private static final String WEIGHT_MESSAGE = "무게는 0.1kg부터 99.9kg까지 소수 첫째 자리까지 입력해 주세요.";

    @NotBlank(message = BOARDING_PASS_NO_MESSAGE)
    @Pattern(regexp = BOARDING_PASS_NO_REGEXP, message = BOARDING_PASS_NO_MESSAGE)
    private final String boardingPassNo;

    // 0.1kg 단위(저울 표시), 정수 2자리까지(230 같은 오타 방지). 소수는 오차가 없도록 BigDecimal로 받는다
    // @Digits는 적힌 자릿수 그대로 세므로 23.50도 소수 둘째 자리로 보고 막는다. 0 이하는 @DecimalMin, 0.05는 @Digits가 막는다
    @NotNull(message = WEIGHT_MESSAGE)
    @DecimalMin(value = "0", inclusive = false, message = WEIGHT_MESSAGE)
    @Digits(integer = 2, fraction = 1, message = WEIGHT_MESSAGE)
    private final BigDecimal weightKg;

    // null은 그대로 두어 @NotBlank·@NotNull이 400을 내게 한다
    @JsonCreator
    public BaggageRegisterRequest(@JsonProperty("boardingPassNo") String boardingPassNo,
                                  @JsonProperty("weightKg") BigDecimal weightKg) {
        this.boardingPassNo = boardingPassNo == null ? null : boardingPassNo.trim().toUpperCase(Locale.ROOT);
        this.weightKg = weightKg;
    }
}
