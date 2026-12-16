package com.companywe.jeonbuktp.dashboard;

import jakarta.annotation.PostConstruct;
import org.springframework.boot.SpringApplication;
import org.springframework.boot.autoconfigure.SpringBootApplication;
import org.springframework.boot.context.properties.ConfigurationPropertiesScan;

import java.util.TimeZone;

/**
 * 전북TP RE100 중계거래 통합관제 대시보드 api.
 * CEMS DB 를 읽기 전용으로 쓰는 조회 서버다. 스케줄러와 쓰기 작업은 두지 않는다.
 */
@SpringBootApplication
@ConfigurationPropertiesScan
public class DashboardApiApplication {

	public static void main(String[] args) {
		SpringApplication.run(DashboardApiApplication.class, args);
	}

	@PostConstruct
	void started() {
		TimeZone.setDefault(TimeZone.getTimeZone("Asia/Seoul"));
	}
}
