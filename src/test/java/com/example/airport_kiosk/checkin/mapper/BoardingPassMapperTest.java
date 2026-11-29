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
        // 시연 데이터에서 이미 체크인한 STU111(YOON SEOYEON, ZZ101 2B)의 체크인 기록을 쓴다
        Long checkinId = jdbcTemplate.queryForObject("SELECT checkin_id FROM CHECKIN WHERE pnr = 'STU111'", Long.class);
        LocalDateTime boardingTime = LocalDateTime.of(2026, 11, 29, 14, 30);
        boardingPassMapper.insert(new BoardingPassVO("TESTPASS01", checkinId, "12", boardingTime,
                LocalDateTime.of(2026, 11, 29, 10, 0)));

        BoardingPassResponse pass = boardingPassMapper.findByBoardingPassNo("TESTPASS01");

        assertThat(pass.getBoardingPassNo()).isEqualTo("TESTPASS01");
        assertThat(pass.getLastName()).isEqualTo("YOON");
        assertThat(pass.getFirstName()).isEqualTo("SEOYEON");
        assertThat(pass.getFlightNo()).isEqualTo("ZZ101");
        assertThat(pass.getDepAirport()).isEqualTo("ICN");
        assertThat(pass.getArrAirport()).isEqualTo("NRT");
        assertThat(pass.getDepTime()).isNotNull();
        assertThat(pass.getSeatNo()).isEqualTo("2B");
        assertThat(pass.getGate()).isEqualTo("12");
        assertThat(pass.getBoardingTime()).isEqualTo(boardingTime);
    }

    @Test
    @DisplayName("없는 탑승권 번호면 null을 돌려준다")
    void returnsNullWhenBoardingPassMissing() {
        assertThat(boardingPassMapper.findByBoardingPassNo("NOSUCHPASS")).isNull();
    }
}
