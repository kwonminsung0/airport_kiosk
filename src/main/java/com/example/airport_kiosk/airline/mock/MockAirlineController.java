package com.example.airport_kiosk.airline.mock;

import com.example.airport_kiosk.common.response.ErrorResponse;
import jakarta.validation.Valid;
import lombok.RequiredArgsConstructor;
import org.springframework.http.HttpStatus;
import org.springframework.http.MediaType;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

/** 가상 항공사 API. 키오스크 코드는 이 클래스를 직접 부르지 않고 HTTP로만 호출한다 */
@RestController
@RequestMapping("/mock-airline")
@RequiredArgsConstructor
public class MockAirlineController {

    private final MockReservationMapper mockReservationMapper;

    // 조회지만 성이 주소와 접속 기록에 남지 않도록 POST 본문으로 받는다
    @PostMapping("/reservations/search")
    public ResponseEntity<Object> findReservation(@Valid @RequestBody MockReservationRequest request) {
        MockReservationResponse reservation =
                mockReservationMapper.findReservation(request.getPnr(), request.getLastName());
        if (reservation == null) {
            // 키오스크가 '주소 없음' 같은 다른 404와 나눌 수 있게 오류 코드를 본문에 담는다
            return ResponseEntity.status(HttpStatus.NOT_FOUND)
                    .contentType(MediaType.APPLICATION_JSON)
                    .body(new ErrorResponse("RESERVATION_NOT_FOUND", "예약을 찾을 수 없습니다."));
        }
        return ResponseEntity.ok(reservation);
    }
}
