package com.example.airport_kiosk.airportinfo.client;

import com.fasterxml.jackson.annotation.JsonProperty;
import java.util.List;

/**
 * 공항공사 실시간 운항정보 API의 응답 구조.
 * 정상 응답은 response, 인증 오류 같은 게이트웨이 오류는 OpenAPI_ServiceResponse로 오므로 둘 다 받을 수 있게 한다
 * (한 응답에는 둘 중 하나만 있다). 쓰지 않는 필드(항공사 이름·게이트 등)는 받지 않는다
 */
record KacFlightResponse(
        Response response,
        @JsonProperty("OpenAPI_ServiceResponse") GatewayError gatewayError) {

    record Response(Header header, Body body) {
    }

    record Header(String resultCode, String resultMsg) {
    }

    record Body(Integer totalCount, Items items) {
    }

    /** 결과가 1건이어도 item은 배열로 온다 */
    record Items(List<Item> item) {
    }

    /**
     * 운항편 한 건.
     * airFln 항공편명, std 예정 시각(HHmm), etd 변경 시각(HHmm), rmkKor 운항 상태(한글),
     * io 출발(O)·도착(I), airport 기준 공항
     */
    record Item(String airFln, String std, String etd, String rmkKor, String io, String airport) {
    }

    record GatewayError(CmmMsgHeader cmmMsgHeader) {
    }

    /** errMsg 예: SERVICE_KEY_IS_NOT_REGISTERED_ERROR, returnReasonCode 예: 30 */
    record CmmMsgHeader(String errMsg, String returnAuthMsg, String returnReasonCode) {
    }
}
