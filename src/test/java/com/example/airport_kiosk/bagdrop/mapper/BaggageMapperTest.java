package com.example.airport_kiosk.bagdrop.mapper;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import com.example.airport_kiosk.bagdrop.dto.BagdropTarget;
import com.example.airport_kiosk.bagdrop.vo.BaggageVO;
import java.math.BigDecimal;
import java.time.LocalDateTime;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.dao.DataIntegrityViolationException;
import org.springframework.dao.DuplicateKeyException;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.test.context.ActiveProfiles;
import org.springframework.transaction.annotation.Transactional;

@SpringBootTest
@ActiveProfiles("test")
@Transactional
class BaggageMapperTest {

    // data.sql의 시연 탑승권: STU111(YOON SEOYEON, ZZ101 2B), VWX222(KANG DOYUN, ZZ101 2C)
    private static final String STU111_PASS = "H7KQ3XW2PA";
    private static final String VWX222_PASS = "M4TZ8RD6NE";
    private static final LocalDateTime REGISTERED_AT = LocalDateTime.of(2026, 11, 30, 14, 0);

    @Autowired
    private BaggageMapper baggageMapper;

    @Autowired
    private JdbcTemplate jdbcTemplate;

    @Test
    @DisplayName("탑승권 번호로 백드랍에 필요한 체크인·항공편·좌석 정보를 조회하고, 수하물이 없으면 태그 번호는 null이다")
    void findsTargetWithoutBaggage() {
        BagdropTarget target = baggageMapper.findTargetByBoardingPassNo(STU111_PASS);

        assertThat(target.getBoardingPassNo()).isEqualTo(STU111_PASS);
        assertThat(target.getPnr()).isEqualTo("STU111");
        assertThat(target.getLastName()).isEqualTo("YOON");
        assertThat(target.getFirstName()).isEqualTo("SEOYEON");
        assertThat(target.getFlightNo()).isEqualTo("ZZ101");
        assertThat(target.getDepAirport()).isEqualTo("ICN");
        assertThat(target.getArrAirport()).isEqualTo("NRT");
        assertThat(target.getDepTime()).isNotNull();
        assertThat(target.getSeatNo()).isEqualTo("2B");
        assertThat(target.getTagNo()).isNull();
    }

    @Test
    @DisplayName("없는 탑승권 번호면 null을 돌려준다")
    void returnsNullWhenBoardingPassMissing() {
        assertThat(baggageMapper.findTargetByBoardingPassNo("NOSUCHPASS")).isNull();
    }

    @Test
    @DisplayName("시퀀스에서 받은 번호로 수하물을 저장하면 조회 결과에 태그 번호가 함께 나온다")
    void insertsBaggageAndFindsTagNo() {
        Long baggageId = baggageMapper.nextBaggageId();
        Long nextId = baggageMapper.nextBaggageId();
        assertThat(nextId).isGreaterThan(baggageId);

        baggageMapper.insert(new BaggageVO(baggageId, STU111_PASS, new BigDecimal("23.0"), "0000000001", REGISTERED_AT));

        assertThat(baggageMapper.findTargetByBoardingPassNo(STU111_PASS).getTagNo()).isEqualTo("0000000001");
        BigDecimal savedWeight = jdbcTemplate.queryForObject(
                "SELECT weight_kg FROM BAGGAGE WHERE baggage_id = ?", BigDecimal.class, baggageId);
        assertThat(savedWeight).isEqualByComparingTo("23");
    }

    @Test
    @DisplayName("같은 탑승권으로 두 번 저장하면 UNIQUE(boarding_pass_no) 위반으로 DuplicateKeyException이 발생한다")
    void rejectsSecondBaggageForSameBoardingPass() {
        baggageMapper.insert(new BaggageVO(baggageMapper.nextBaggageId(), STU111_PASS,
                new BigDecimal("10.0"), "0000000001", REGISTERED_AT));

        assertThatThrownBy(() -> baggageMapper.insert(new BaggageVO(baggageMapper.nextBaggageId(), STU111_PASS,
                new BigDecimal("10.0"), "0000000002", REGISTERED_AT)))
                .isInstanceOf(DuplicateKeyException.class);
    }

    @Test
    @DisplayName("다른 탑승권이라도 같은 태그 번호로 저장하면 UNIQUE(tag_no) 위반으로 DuplicateKeyException이 발생한다")
    void rejectsDuplicateTagNo() {
        baggageMapper.insert(new BaggageVO(baggageMapper.nextBaggageId(), STU111_PASS,
                new BigDecimal("10.0"), "0000000001", REGISTERED_AT));

        assertThatThrownBy(() -> baggageMapper.insert(new BaggageVO(baggageMapper.nextBaggageId(), VWX222_PASS,
                new BigDecimal("10.0"), "0000000001", REGISTERED_AT)))
                .isInstanceOf(DuplicateKeyException.class);
    }

    @Test
    @DisplayName("무게가 0이면 CHECK(weight_kg > 0) 위반으로 저장되지 않는다")
    void rejectsZeroWeight() {
        assertThatThrownBy(() -> baggageMapper.insert(new BaggageVO(baggageMapper.nextBaggageId(), STU111_PASS,
                BigDecimal.ZERO, "0000000001", REGISTERED_AT)))
                .isInstanceOf(DataIntegrityViolationException.class)
                .isNotInstanceOf(DuplicateKeyException.class);
    }
}
