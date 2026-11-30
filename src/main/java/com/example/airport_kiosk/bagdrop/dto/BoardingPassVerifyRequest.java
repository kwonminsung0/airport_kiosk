package com.example.airport_kiosk.bagdrop.dto;

import com.fasterxml.jackson.annotation.JsonCreator;
import com.fasterxml.jackson.annotation.JsonProperty;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Pattern;
import java.util.Locale;
import lombok.Getter;

/** 탑승권 확인 요청 (바코드 스캔 대신 번호 입력). 생성자에서 입력값을 정리한 뒤 형식을 검증한다 */
@Getter
public class BoardingPassVerifyRequest {

    // 수하물 등록 요청도 같은 규칙을 쓰도록 패키지 안에 공개한다
    static final String BOARDING_PASS_NO_MESSAGE = "탑승권 번호는 영문·숫자 10자리로 입력해 주세요.";
    static final String BOARDING_PASS_NO_REGEXP = "[A-Z0-9]{10}";

    @NotBlank(message = BOARDING_PASS_NO_MESSAGE)
    @Pattern(regexp = BOARDING_PASS_NO_REGEXP, message = BOARDING_PASS_NO_MESSAGE)
    private final String boardingPassNo;

    // null은 그대로 두어 @NotBlank가 400을 내게 한다
    @JsonCreator
    public BoardingPassVerifyRequest(@JsonProperty("boardingPassNo") String boardingPassNo) {
        this.boardingPassNo = boardingPassNo == null ? null : boardingPassNo.trim().toUpperCase(Locale.ROOT);
    }
}
