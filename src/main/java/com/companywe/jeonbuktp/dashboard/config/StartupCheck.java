package com.companywe.jeonbuktp.dashboard.config;

import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.boot.ApplicationArguments;
import org.springframework.boot.ApplicationRunner;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Component;

/**
 * 서버가 뜰 때 CEMS DB 연결을 한 번 확인해 결과를 로그에 남긴다.
 * 실패해도 서버는 그대로 둔다. DB 가 복구되거나 접속 정보를 고쳐 다시 띄우면 조회가 된다.
 */
@Slf4j
@Component
@RequiredArgsConstructor
public class StartupCheck implements ApplicationRunner {
    private final JdbcTemplate jdbcTemplate;

    @Override
    public void run(ApplicationArguments args) {
        try {
            jdbcTemplate.queryForObject("SELECT 1", Integer.class);
            log.info("[startup] CEMS DB 연결 확인");
        } catch (Exception e) {
            log.error("[startup] CEMS DB 에 연결하지 못했습니다. DB_HOST, DB_PORT, DB_NAME, DB_USER, DB_PASSWORD 를 확인하세요. 원인: {}", e.getMessage());
        }
    }
}
