package com.example.airport_kiosk.bagdrop.controller;

import com.example.airport_kiosk.bagdrop.dto.BaggageRegisterRequest;
import com.example.airport_kiosk.bagdrop.dto.BaggageRegisterResponse;
import com.example.airport_kiosk.bagdrop.dto.BoardingPassVerifyRequest;
import com.example.airport_kiosk.bagdrop.dto.BoardingPassVerifyResponse;
import com.example.airport_kiosk.bagdrop.service.BagdropService;
import jakarta.validation.Valid;
import lombok.RequiredArgsConstructor;
import org.springframework.http.HttpStatus;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.ResponseStatus;
import org.springframework.web.bind.annotation.RestController;

@RestController
@RequestMapping("/api/bagdrop")
@RequiredArgsConstructor
public class BagdropController {

    private final BagdropService bagdropService;

    // 바코드 스캔 대신 번호를 입력받는다. 탑승권 번호로 이름이 조회되므로 주소가 아니라 본문으로 받는다
    @PostMapping("/boarding-passes/verify")
    public BoardingPassVerifyResponse verifyBoardingPass(@Valid @RequestBody BoardingPassVerifyRequest request) {
        return bagdropService.verifyBoardingPass(request.getBoardingPassNo());
    }

    // 수하물이라는 새 자원을 만들었으므로 201 Created로 응답한다
    @PostMapping("/baggages")
    @ResponseStatus(HttpStatus.CREATED)
    public BaggageRegisterResponse registerBaggage(@Valid @RequestBody BaggageRegisterRequest request) {
        return bagdropService.registerBaggage(request.getBoardingPassNo(), request.getWeightKg());
    }
}
