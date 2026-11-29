package com.example.airport_kiosk.checkin.service;

import org.springframework.jdbc.core.JdbcTemplate;

/** 커밋까지 하는 체크인 테스트가 남긴 탑승권·체크인 기록·좌석 배정을 지운다 (FK 때문에 탑승권부터) */
final class TestCheckinCleaner {

    private TestCheckinCleaner() {
    }

    static void clean(JdbcTemplate jdbcTemplate, String pnr) {
        jdbcTemplate.update(
                "DELETE FROM BOARDING_PASS WHERE checkin_id IN (SELECT checkin_id FROM CHECKIN WHERE pnr = ?)", pnr);
        jdbcTemplate.update("DELETE FROM CHECKIN WHERE pnr = ?", pnr);
        jdbcTemplate.update("UPDATE SEAT SET status = 'AVAILABLE', pnr = NULL WHERE pnr = ?", pnr);
    }
}
