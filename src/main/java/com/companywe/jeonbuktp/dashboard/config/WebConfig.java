package com.companywe.jeonbuktp.dashboard.config;

import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.web.servlet.config.annotation.CorsRegistry;
import org.springframework.web.servlet.config.annotation.WebMvcConfigurer;

import java.time.Clock;
import java.time.ZoneId;

@Configuration
public class WebConfig implements WebMvcConfigurer {
    /** 화면의 "금일", "당월", 15분 구간은 모두 한국 시간 기준이다 */
    public static final ZoneId ZONE = ZoneId.of("Asia/Seoul");

    @Bean
    public Clock clock() {
        return Clock.system(ZONE);
    }

    @Override
    public void addCorsMappings(CorsRegistry registry) {
        registry.addMapping("/**") // CORS를 적용할 URL패턴 정의
                .allowedOriginPatterns("*") // 자원 공유를 허락할 Origin 지정
                .allowedMethods("GET", "OPTIONS") // 대시보드는 조회만 한다
                .allowCredentials(false)
                .maxAge(3000); // 설정 시간만큼 pre-flight 리퀘스트 캐싱
    }
}
