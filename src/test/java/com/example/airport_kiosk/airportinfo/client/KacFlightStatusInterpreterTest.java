package com.example.airport_kiosk.airportinfo.client;

import static org.assertj.core.api.Assertions.assertThat;

import com.example.airport_kiosk.airportinfo.client.KacFlightStatusInterpreter.Interpretation;
import com.example.airport_kiosk.airportinfo.dto.FlightStatus;
import java.io.IOException;
import java.io.InputStream;
import java.time.LocalTime;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import tools.jackson.databind.json.JsonMapper;

class KacFlightStatusInterpreterTest {

    private static final String AIRPORT = "GMP";
    private final JsonMapper jsonMapper = JsonMapper.builder().build();

    // ===== 실제 응답 샘플 (2026-12-16 호출, 인증키 제거) =====

    @Test
    @DisplayName("실제 단건 응답(KE1013, rmkKor 출발)은 정상이고, std와 etd가 달라도 지연으로 보지 않는다")
    void interpretsRealSingleResponse() throws IOException {
        Interpretation result = interpret(sample("kac/kac-sample-single.json"), "KE1013");

        assertThat(result.status()).isEqualTo(FlightStatus.NORMAL);
        assertThat(result.changedTime()).isNull();
        assertThat(result.resultCode()).isEqualTo("00");
        assertThat(result.success()).isTrue();
    }

    @Test
    @DisplayName("실제 목록 응답(10건)에서 요청한 편명의 항목을 찾아 상태를 판단한다")
    void findsRequestedFlightInRealList() throws IOException {
        KacFlightResponse list = sample("kac/kac-sample-list.json");

        assertThat(interpret(list, "OZ8905").status()).isEqualTo(FlightStatus.NORMAL);
        assertThat(interpret(list, "KE1013").status()).isEqualTo(FlightStatus.NORMAL);
    }

    @Test
    @DisplayName("실제 목록 응답에 요청한 편명이 없으면 확인 불가이고, 결과 없음이므로 실패로 기록한다")
    void unknownWhenRequestedFlightNotInRealList() throws IOException {
        Interpretation result = interpret(sample("kac/kac-sample-list.json"), "KE9999");

        assertThat(result.status()).isEqualTo(FlightStatus.UNKNOWN);
        assertThat(result.resultCode()).isEqualTo("00");
        assertThat(result.success()).isFalse();
    }

    @Test
    @DisplayName("실제 게이트웨이 오류 응답(등록되지 않은 키)은 확인 불가이고, 결과 코드 30과 errMsg를 남긴다")
    void interpretsRealGatewayError() throws IOException {
        Interpretation result = interpret(sample("kac/kac-sample-error-key.json"), "KE1013");

        assertThat(result.status()).isEqualTo(FlightStatus.UNKNOWN);
        assertThat(result.resultCode()).isEqualTo("30");
        assertThat(result.success()).isFalse();
        assertThat(result.detail()).isEqualTo("errMsg=SERVICE_KEY_IS_NOT_REGISTERED_ERROR");
    }

    // ===== 직접 만든 응답 =====
    // "지연"·"결항"은 실제 응답에서 아직 확인하지 못한 가정한 글자다 (실제로 확인한 값은 "출발"뿐).
    // 실제 글자를 확인하면 이 테스트의 값과 해석 규칙을 함께 고친다.

    @Test
    @DisplayName("(가정한 값) rmkKor가 지연이면 지연이고, etd를 변경 시각으로 읽는다")
    void delayedWithChangedTime() throws IOException {
        Interpretation result = interpret(json(item("KE1013", "O", "GMP", "0630", "0710", "지연")), "KE1013");

        assertThat(result.status()).isEqualTo(FlightStatus.DELAYED);
        assertThat(result.changedTime()).isEqualTo(LocalTime.of(7, 10));
        assertThat(result.resultCode()).isEqualTo("00");
        assertThat(result.success()).isTrue();
    }

    @Test
    @DisplayName("(가정한 값) 지연인데 etd 형식이 HHmm이 아니면 상태는 지연, 변경 시각은 없음")
    void delayedWithoutValidChangedTime() throws IOException {
        Interpretation result = interpret(json(item("KE1013", "O", "GMP", "0630", "7:10", "지연")), "KE1013");

        assertThat(result.status()).isEqualTo(FlightStatus.DELAYED);
        assertThat(result.changedTime()).isNull();
    }

    @Test
    @DisplayName("(가정한 값) rmkKor가 결항이면 결항이다")
    void cancelled() throws IOException {
        Interpretation result = interpret(json(item("KE1013", "O", "GMP", "0630", "0630", "결항")), "KE1013");

        assertThat(result.status()).isEqualTo(FlightStatus.CANCELLED);
        assertThat(result.changedTime()).isNull();
        assertThat(result.success()).isTrue();
    }

    @Test
    @DisplayName("목록에 없는 rmkKor 값이면 확인 불가지만 통신은 정상이므로 00·성공으로 기록하고, 그 값을 남긴다")
    void unknownRemarkIsSuccessfulCommunication() throws IOException {
        Interpretation result = interpret(json(item("KE1013", "O", "GMP", "0630", "0630", "탑승준비")), "KE1013");

        assertThat(result.status()).isEqualTo(FlightStatus.UNKNOWN);
        assertThat(result.resultCode()).isEqualTo("00");
        assertThat(result.success()).isTrue();
        assertThat(result.detail()).isEqualTo("모르는 운항 상태: 탑승준비");
    }

    @Test
    @DisplayName("rmkKor가 빈 값이어도 모르는 값으로 보고 확인 불가로 판단한다")
    void blankRemarkIsUnknown() throws IOException {
        Interpretation result = interpret(json(item("KE1013", "O", "GMP", "0630", "0630", "")), "KE1013");

        assertThat(result.status()).isEqualTo(FlightStatus.UNKNOWN);
        assertThat(result.success()).isTrue();
    }

    @Test
    @DisplayName("resultCode가 00이 아니면 확인 불가이고, 그 결과 코드로 실패를 기록한다")
    void unknownWhenResultCodeIsNotNormal() throws IOException {
        Interpretation result = interpret(jsonWithHeader("99", item("KE1013", "O", "GMP", "0630", "0630", "출발")),
                "KE1013");

        assertThat(result.status()).isEqualTo(FlightStatus.UNKNOWN);
        assertThat(result.resultCode()).isEqualTo("99");
        assertThat(result.success()).isFalse();
    }

    @Test
    @DisplayName("items.item이 비어 있으면 결과 없음이므로 확인 불가, 실패로 기록한다")
    void unknownWhenNoItems() throws IOException {
        Interpretation result = interpret(json(""), "KE1013");

        assertThat(result.status()).isEqualTo(FlightStatus.UNKNOWN);
        assertThat(result.resultCode()).isEqualTo("00");
        assertThat(result.success()).isFalse();
    }

    @Test
    @DisplayName("편명은 같아도 도착편이거나 다른 공항 기준이면 요청한 결과가 아니므로 확인 불가")
    void unknownWhenIoOrAirportDiffers() throws IOException {
        assertThat(interpret(json(item("KE1013", "I", "GMP", "0630", "0630", "출발")), "KE1013").status())
                .isEqualTo(FlightStatus.UNKNOWN);
        assertThat(interpret(json(item("KE1013", "O", "CJU", "0630", "0630", "출발")), "KE1013").status())
                .isEqualTo(FlightStatus.UNKNOWN);
    }

    @Test
    @DisplayName("정상 응답 구조도 게이트웨이 오류 구조도 아니면 응답 형식 이상으로 확인 불가, 실패로 기록한다")
    void unknownWhenNeitherStructure() throws IOException {
        Interpretation result = interpret(jsonMapper.readValue("{}", KacFlightResponse.class), "KE1013");

        assertThat(result.status()).isEqualTo(FlightStatus.UNKNOWN);
        assertThat(result.resultCode()).isEqualTo("ERROR");
        assertThat(result.success()).isFalse();
    }

    private Interpretation interpret(KacFlightResponse response, String opsFlightNo) {
        return KacFlightStatusInterpreter.interpret(response, opsFlightNo, AIRPORT);
    }

    private KacFlightResponse sample(String path) throws IOException {
        try (InputStream in = getClass().getClassLoader().getResourceAsStream(path)) {
            return jsonMapper.readValue(in, KacFlightResponse.class);
        }
    }

    private KacFlightResponse json(String items) {
        return jsonWithHeader("00", items);
    }

    // 실제 응답과 같은 구조. 쓰지 않는 필드(항공사 이름·게이트 등)는 넣지 않는다
    private KacFlightResponse jsonWithHeader(String resultCode, String items) {
        String json = """
                {"response":{"header":{"resultCode":"%s","resultMsg":"NORMAL SERVICE."},
                 "body":{"numOfRows":10,"pageNo":1,"totalCount":1,"items":{"item":[%s]}}}}
                """.formatted(resultCode, items);
        return jsonMapper.readValue(json, KacFlightResponse.class);
    }

    private String item(String airFln, String io, String airport, String std, String etd, String rmkKor) {
        return """
                {"airFln":"%s","io":"%s","airport":"%s","city":"CJU","line":"국내",
                 "std":"%s","etd":"%s","rmkKor":"%s","rmkEng":""}
                """.formatted(airFln, io, airport, std, etd, rmkKor);
    }
}
