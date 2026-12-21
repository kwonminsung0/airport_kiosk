package com.example.airport_kiosk.airportinfo.client;

import com.example.airport_kiosk.airportinfo.client.KacFlightResponse.CmmMsgHeader;
import com.example.airport_kiosk.airportinfo.client.KacFlightResponse.Item;
import com.example.airport_kiosk.airportinfo.dto.FlightStatus;
import java.time.LocalTime;
import java.time.format.DateTimeFormatter;
import java.time.format.DateTimeParseException;
import java.util.List;
import java.util.Set;

/**
 * 공항공사 운항정보 응답을 운항 상태로 바꾼다. 연계 로그에 남길 결과 코드와 성공 여부도 함께 정한다.
 * HTTP 호출과 분리해 실제 응답 샘플로 바로 테스트할 수 있게 했다
 */
final class KacFlightStatusInterpreter {

    private static final String NORMAL_RESULT_CODE = "00";
    private static final String ERROR_RESULT_CODE = "ERROR";
    private static final String DEPARTURE = "O";

    // 상태는 rmkKor로만 판단한다. 아래 정상 값은 실제 응답(2026-12-16·18)에서 확인한 글자다.
    // rmkKor가 null이거나 빈 값이면 아직 수속 전인 예정 편이라 정상으로 본다 (interpret 참고)
    private static final Set<String> NORMAL_REMARKS = Set.of("수속중", "탑승장 입장", "탑승중", "마감예정", "탑승구 변경", "출발");
    // "지연"은 실제로 확인한 값, "결항"은 실제 글자를 아직 확인하지 못한 가정한 값이다
    private static final String DELAYED_REMARK = "지연";
    private static final String CANCELLED_REMARK = "결항";

    private static final DateTimeFormatter HHMM = DateTimeFormatter.ofPattern("HHmm");

    private KacFlightStatusInterpreter() {
    }

    /**
     * 해석 결과.
     *
     * @param changedTime 지연일 때의 변경 시각 (그 밖에는 null)
     * @param resultCode  연계 로그의 결과 코드 (정상 00, 게이트웨이 오류는 returnReasonCode)
     * @param success     연계 로그의 성공 여부 (결과 없음·오류는 false)
     * @param detail      로그에 남길 설명 (errMsg, 모르는 상태 값 등. 없으면 null)
     */
    record Interpretation(FlightStatus status, LocalTime changedTime, String resultCode, boolean success,
                          String detail) {

        static Interpretation failure(String resultCode, String detail) {
            return new Interpretation(FlightStatus.UNKNOWN, null, resultCode, false, detail);
        }
    }

    /**
     * @param opsFlightNo 요청한 운항 편명 (예: KE1013)
     * @param airport     요청한 기준 공항 (키오스크 설치 공항, 예: GMP)
     */
    static Interpretation interpret(KacFlightResponse response, String opsFlightNo, String airport) {
        // 1. 응답 구조 확인: 정상 구조가 아니면 게이트웨이 오류인지 본다
        if (response.response() == null) {
            return interpretGatewayError(response);
        }
        KacFlightResponse.Header header = response.response().header();
        if (header == null || !NORMAL_RESULT_CODE.equals(header.resultCode())) {
            String resultCode = (header == null || header.resultCode() == null)
                    ? ERROR_RESULT_CODE : header.resultCode();
            return Interpretation.failure(resultCode, "resultCode가 00이 아님");
        }

        // 2. 요청한 편명의 출발편 찾기 (결과가 없으면 F-4의 '결과 없음')
        Item item = findRequestedItem(response, opsFlightNo, airport);
        if (item == null) {
            return Interpretation.failure(NORMAL_RESULT_CODE, "요청한 편명의 결과 없음");
        }

        // 3. rmkKor로 상태 판단. std와 etd의 차이로는 판단하지 않는다 (실제 '출발' 편도 차이가 있었다)
        // 앞뒤 공백을 지우고 비교한다 (rmkEng에는 "BOARDING  "처럼 뒤 공백이 붙어 온다)
        String remark = item.rmkKor() == null ? "" : item.rmkKor().trim();
        // null·빈 값: 체크인 가능 시간의 편은 대부분 아직 값이 없다. 결항·지연은 값으로 명시되어 온다
        if (remark.isEmpty()) {
            return new Interpretation(FlightStatus.NORMAL, null, NORMAL_RESULT_CODE, true, null);
        }
        if (CANCELLED_REMARK.equals(remark)) {
            return new Interpretation(FlightStatus.CANCELLED, null, NORMAL_RESULT_CODE, true, null);
        }
        if (DELAYED_REMARK.equals(remark)) {
            // 출발 전 지연 편은 etd가 null로 올 수 있다. 그때는 변경 시각 없이 지연만 안내한다
            return new Interpretation(FlightStatus.DELAYED, parseTime(item.etd()), NORMAL_RESULT_CODE, true, null);
        }
        if (NORMAL_REMARKS.contains(remark)) {
            return new Interpretation(FlightStatus.NORMAL, null, NORMAL_RESULT_CODE, true, null);
        }
        // 모르는 값: 통신은 정상이므로 00·성공으로 기록하고, 실제 상태 글자를 모으기 위해 값을 남긴다
        return new Interpretation(FlightStatus.UNKNOWN, null, NORMAL_RESULT_CODE, true, "모르는 운항 상태: " + remark);
    }

    // 게이트웨이 오류는 returnReasonCode(예: 30)를 결과 코드로, errMsg를 설명으로 남긴다
    private static Interpretation interpretGatewayError(KacFlightResponse response) {
        if (response.gatewayError() == null || response.gatewayError().cmmMsgHeader() == null) {
            return Interpretation.failure(ERROR_RESULT_CODE, "응답 형식 이상");
        }
        CmmMsgHeader error = response.gatewayError().cmmMsgHeader();
        String resultCode = error.returnReasonCode() == null ? ERROR_RESULT_CODE : error.returnReasonCode();
        return Interpretation.failure(resultCode, "errMsg=" + error.errMsg());
    }

    // 편명이 같아도 도착편이거나 다른 공항 기준이면 요청한 결과가 아니다
    private static Item findRequestedItem(KacFlightResponse response, String opsFlightNo, String airport) {
        KacFlightResponse.Body body = response.response().body();
        if (body == null || body.items() == null) {
            return null;
        }
        List<Item> items = body.items().item();
        if (items == null) {
            return null;
        }
        for (Item item : items) {
            if (opsFlightNo.equals(item.airFln()) && DEPARTURE.equals(item.io()) && airport.equals(item.airport())) {
                return item;
            }
        }
        return null;
    }

    // HHmm(예: 0641)이 아니면 변경 시각 없이 상태만 안내한다
    private static LocalTime parseTime(String hhmm) {
        if (hhmm == null) {
            return null;
        }
        try {
            return LocalTime.parse(hhmm, HHMM);
        } catch (DateTimeParseException e) {
            return null;
        }
    }
}
