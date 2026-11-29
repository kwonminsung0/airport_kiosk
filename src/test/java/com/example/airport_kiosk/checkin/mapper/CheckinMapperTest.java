package com.example.airport_kiosk.checkin.mapper;

import static org.assertj.core.api.Assertions.assertThat;

import com.example.airport_kiosk.checkin.vo.CheckinVO;
import java.time.LocalDateTime;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.test.context.ActiveProfiles;
import org.springframework.transaction.annotation.Transactional;

@SpringBootTest
@ActiveProfiles("test")
@Transactional
class CheckinMapperTest {

    @Autowired
    private CheckinMapper checkinMapper;

    @Autowired
    private JdbcTemplate jdbcTemplate;

    @Test
    @DisplayName("예약번호로 체크인 기록의 수를 센다")
    void countsByPnr() {
        jdbcTemplate.update("""
                INSERT INTO CHECKIN (checkin_id, pnr, last_name, first_name, flight_id, seat_id, checked_in_at)
                SELECT SEQ_CHECKIN.NEXTVAL, 'ABC123', 'KIM', 'MINSU', s.flight_id, s.seat_id, SYSTIMESTAMP
                FROM SEAT s WHERE s.seat_id = (SELECT MIN(seat_id) FROM SEAT)
                """);

        assertThat(checkinMapper.countByPnr("ABC123")).isEqualTo(1);
        assertThat(checkinMapper.countByPnr("DEF456")).isZero();
    }

    @Test
    @DisplayName("체크인 기록을 저장하면 시퀀스로 만든 checkin_id가 VO에 채워진다")
    void insertsCheckinWithSequenceId() {
        Long flightId = jdbcTemplate.queryForObject("SELECT flight_id FROM FLIGHT WHERE flight_no = 'ZZ101'", Long.class);
        Long seatId = jdbcTemplate.queryForObject(
                "SELECT seat_id FROM SEAT WHERE flight_id = ? AND seat_no = '5A'", Long.class, flightId);
        CheckinVO checkin = new CheckinVO(null, "ABC123", "KIM", "MINSU", flightId, seatId,
                LocalDateTime.of(2026, 11, 29, 10, 0));

        checkinMapper.insert(checkin);

        assertThat(checkin.getCheckinId()).isNotNull();
        Long savedSeatId = jdbcTemplate.queryForObject(
                "SELECT seat_id FROM CHECKIN WHERE checkin_id = ?", Long.class, checkin.getCheckinId());
        assertThat(savedSeatId).isEqualTo(seatId);
        assertThat(checkinMapper.countByPnr("ABC123")).isEqualTo(1);
    }
}
