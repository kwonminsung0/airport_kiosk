package com.example.airport_kiosk.checkin.mapper;

import static org.assertj.core.api.Assertions.assertThat;

import com.example.airport_kiosk.checkin.dto.BoardingPassResponse;
import com.example.airport_kiosk.checkin.vo.BoardingPassVO;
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
class BoardingPassMapperTest {

    @Autowired
    private BoardingPassMapper boardingPassMapper;

    @Autowired
    private JdbcTemplate jdbcTemplate;

    @Test
    @DisplayName("탑승권을 저장한 뒤 번호로 조회하면 이름·편명·좌석·게이트·탑승 시각을 함께 돌려준다")
    void insertsAndFindsBoardingPass() {
        // 시연 승객은 이미 탑승권이 있어(UNIQUE(checkin_id)) 탑승권이 없는 체크인 기록을 새로 만든다 (테스트 후 롤백)
        jdbcTemplate.update("""
                INSERT INTO CHECKIN (checkin_id, pnr, last_name, first_name, flight_id, seat_id, checked_in_at)
                SELECT SEQ_CHECKIN.NEXTVAL, 'ABC123', 'KIM', 'MINSU', s.flight_id, s.seat_id, SYSTIMESTAMP
                FROM SEAT s JOIN FLIGHT f ON f.flight_id = s.flight_id
                WHERE f.flight_no = 'ZZ101' AND s.seat_no = '5A'
                """);
        Long checkinId = jdbcTemplate.queryForObject("SELECT checkin_id FROM CHECKIN WHERE pnr = 'ABC123'", Long.class);
        LocalDateTime boardingTime = LocalDateTime.of(2026, 11, 29, 14, 30);
        boardingPassMapper.insert(new BoardingPassVO("TESTPASS01", checkinId, "12", boardingTime,
                LocalDateTime.of(2026, 11, 29, 10, 0)));

        BoardingPassResponse pass = boardingPassMapper.findByBoardingPassNo("TESTPASS01");

        assertThat(pass.getBoardingPassNo()).isEqualTo("TESTPASS01");
        assertThat(pass.getLastName()).isEqualTo("KIM");
        assertThat(pass.getFirstName()).isEqualTo("MINSU");
        assertThat(pass.getFlightNo()).isEqualTo("ZZ101");
        assertThat(pass.getDepAirport()).isEqualTo("ICN");
        assertThat(pass.getArrAirport()).isEqualTo("NRT");
        assertThat(pass.getDepTime()).isNotNull();
        assertThat(pass.getSeatNo()).isEqualTo("5A");
        assertThat(pass.getGate()).isEqualTo("12");
        assertThat(pass.getBoardingTime()).isEqualTo(boardingTime);
    }

    @Test
    @DisplayName("없는 탑승권 번호면 null을 돌려준다")
    void returnsNullWhenBoardingPassMissing() {
        assertThat(boardingPassMapper.findByBoardingPassNo("NOSUCHPASS")).isNull();
    }

    @Test
    @DisplayName("예약번호로 조회하면 그 예약의 탑승권 번호를, 체크인하지 않은 예약이면 null을 돌려준다")
    void findsBoardingPassNoByPnr() {
        // data.sql: STU111은 체크인·탑승권 발급 완료, ABC123은 체크인 전
        assertThat(boardingPassMapper.findBoardingPassNoByPnr("STU111")).isEqualTo("H7KQ3XW2PA");
        assertThat(boardingPassMapper.findBoardingPassNoByPnr("ABC123")).isNull();
    }
}
