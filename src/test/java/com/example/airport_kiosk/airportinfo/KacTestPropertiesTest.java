package com.example.airport_kiosk.airportinfo;

import static org.assertj.core.api.Assertions.assertThat;

import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.test.context.ActiveProfiles;

/**
 * application.yml은 .env를 읽으므로, 개발자 PC에 실제 인증키가 있으면 테스트도 실제 API를 부를 수 있다.
 * 테스트용 주소와 가짜 키가 .env 파일과 환경 변수(셸에서 .env를 내보낸 경우)보다 우선하는지 확인한다.
 * 환경 변수는 application-test.yml보다 우선하므로, build.gradle의 test 작업이 같은 값을 Java 시스템 속성으로도 준다
 */
@SpringBootTest
@ActiveProfiles("test")
class KacTestPropertiesTest {

    private static final String TEST_BASE_URL = "http://localhost:1/mock-kac";
    private static final String FAKE_KEY = "TestKey%2Babc%3D%3D";

    @Value("${kac.base-url}")
    private String baseUrl;

    @Value("${kac.service-key}")
    private String serviceKey;

    @Test
    @DisplayName("테스트는 실제 공항공사 주소가 아니라 아무도 응답하지 않는 로컬 주소를 쓴다")
    void usesLocalBaseUrl() {
        assertThat(baseUrl).isEqualTo(TEST_BASE_URL);
    }

    // isEqualTo는 실패할 때 실제 값을 보고서에 남겨 실제 키가 노출될 수 있다. 같은지 여부만 비교한다
    @Test
    @DisplayName("테스트는 .env의 실제 인증키가 아니라 가짜 키를 쓴다")
    void usesFakeServiceKey() {
        assertThat(FAKE_KEY.equals(serviceKey))
                .as("kac.service-key가 테스트용 가짜 키가 아니다 (값은 보안상 출력하지 않음)")
                .isTrue();
    }
}
