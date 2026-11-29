package com.example.airport_kiosk.checkin.controller;

import com.example.airport_kiosk.checkin.dto.BoardingPassResponse;
import com.example.airport_kiosk.checkin.dto.CheckinRequest;
import com.example.airport_kiosk.checkin.dto.ReservationLookupRequest;
import com.example.airport_kiosk.checkin.dto.ReservationLookupResponse;
import com.example.airport_kiosk.checkin.service.CheckinService;
import jakarta.validation.Valid;
import lombok.RequiredArgsConstructor;
import org.springframework.http.HttpStatus;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.ResponseStatus;
import org.springframework.web.bind.annotation.RestController;

@RestController
@RequestMapping("/api/checkin")
@RequiredArgsConstructor
public class CheckinController {

    private final CheckinService checkinService;

    @PostMapping("/reservations/lookup")
    public ReservationLookupResponse lookupReservation(@Valid @RequestBody ReservationLookupRequest request) {
        return checkinService.lookupReservation(request.getPnr(), request.getLastName());
    }

    // 탑승권이라는 새 자원을 만들었으므로 201 Created로 응답한다
    @PostMapping
    @ResponseStatus(HttpStatus.CREATED)
    public BoardingPassResponse checkin(@Valid @RequestBody CheckinRequest request) {
        return checkinService.checkin(request.getPnr(), request.getLastName(), request.getSeatId());
    }

    @GetMapping("/boarding-passes/{boardingPassNo}")
    public BoardingPassResponse getBoardingPass(@PathVariable String boardingPassNo) {
        return checkinService.getBoardingPass(boardingPassNo);
    }
}
