package com.companywe.jeonbuktp.dashboard.controller;

import com.companywe.jeonbuktp.dashboard.service.DashboardService;
import com.companywe.xergy.commons.ResponseUtil;
import lombok.RequiredArgsConstructor;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

/** 통합관제 화면 한 장의 값 (공급 · A 발전소, 실시간 수급 밸런스, 금일 수급 추이, 에너지량, 수요 · RE100 수용가) */
@RestController
@RequestMapping("/dashboard")
@RequiredArgsConstructor
public class DashboardController {
    private final DashboardService dashboardService;

    @GetMapping
    public ResponseEntity getDashboard() {
        return ResponseUtil.SUCCESS(dashboardService.getDashboard());
    }
}
