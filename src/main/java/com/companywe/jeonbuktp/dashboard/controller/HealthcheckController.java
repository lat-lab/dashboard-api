package com.companywe.jeonbuktp.dashboard.controller;

import com.companywe.xergy.commons.ResponseUtil;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RestController;

@RestController
public class HealthcheckController {

    @GetMapping("/api")
    public ResponseEntity healthCheck() {
        return ResponseUtil.SUCCESS("Dashboard Api Server is alive.");
    }
}
