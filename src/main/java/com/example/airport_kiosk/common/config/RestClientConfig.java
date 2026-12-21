package com.example.airport_kiosk.common.config;

import java.time.Duration;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.http.client.SimpleClientHttpRequestFactory;
import org.springframework.web.client.RestClient;
import org.springframework.web.util.DefaultUriBuilderFactory;
import org.springframework.web.util.DefaultUriBuilderFactory.EncodingMode;

@Configuration
public class RestClientConfig {

    @Bean
    public RestClient airlineRestClient(
            @Value("${airline.base-url}") String baseUrl,
            @Value("${airline.connect-timeout}") Duration connectTimeout,
            @Value("${airline.read-timeout}") Duration readTimeout) {
        SimpleClientHttpRequestFactory requestFactory = new SimpleClientHttpRequestFactory();
        requestFactory.setConnectTimeout(connectTimeout);
        requestFactory.setReadTimeout(readTimeout);
        return RestClient.builder()
                .baseUrl(baseUrl)
                .requestFactory(requestFactory)
                .build();
    }

    // 공항공사 연계는 항공사 연계와 타임아웃을 따로 둔다 (부가 정보라 더 짧게 기다린다)
    @Bean
    public RestClient kacRestClient(
            @Value("${kac.base-url}") String baseUrl,
            @Value("${kac.connect-timeout}") Duration connectTimeout,
            @Value("${kac.read-timeout}") Duration readTimeout) {
        SimpleClientHttpRequestFactory requestFactory = new SimpleClientHttpRequestFactory();
        requestFactory.setConnectTimeout(connectTimeout);
        requestFactory.setReadTimeout(readTimeout);
        return RestClient.builder()
                .uriBuilderFactory(kacUriBuilderFactory(baseUrl))
                .requestFactory(requestFactory)
                .build();
    }

    /**
     * 공공데이터포털 인증키는 이미 인코딩된 값(%2B 등)이라, 한 번 더 인코딩하면 %가 %25로 바뀌어 인증 오류가 난다.
     * 그래서 공항공사 주소는 인코딩하지 않는다(NONE). 인증키 외의 값은 KacFlightClient가 직접 인코딩한다.
     * 테스트도 이 메서드로 같은 설정을 쓰게 해서, 실제로 나가는 주소를 검증한다
     */
    public static DefaultUriBuilderFactory kacUriBuilderFactory(String baseUrl) {
        DefaultUriBuilderFactory factory = new DefaultUriBuilderFactory(baseUrl);
        factory.setEncodingMode(EncodingMode.NONE);
        return factory;
    }
}
