package com.example.airport_kiosk.airportinfo.mock;

import java.util.List;

/**
 * 가상 공항공사 API의 응답. 실제 응답과 같은 구조이며, 결과가 0건이면 실제처럼 item이 빈 배열이다.
 * 키오스크의 KacFlightResponse를 함께 쓰지 않는다 (외부 시스템처럼 분리하기 위해).
 * 키오스크가 쓰지 않는 필드(항공사 이름·게이트 등)는 넣지 않는다
 */
public record MockKacResponse(Response response) {

    public record Response(Header header, Body body) {
    }

    public record Header(String resultCode, String resultMsg) {
    }

    public record Body(int numOfRows, int pageNo, int totalCount, Items items) {
    }

    public record Items(List<Item> item) {
    }

    /** std 예정 시각, etd 변경 시각 (HHmm). io 출발은 O, city 상대 도시, airport 기준 공항 */
    public record Item(String airFln, String std, String etd, String io, String line,
                       String rmkKor, String rmkEng, String city, String airport) {
    }

    static MockKacResponse of(List<Item> items) {
        return new MockKacResponse(new Response(
                new Header("00", "NORMAL SERVICE."),
                new Body(10, 1, items.size(), new Items(items))));
    }
}
