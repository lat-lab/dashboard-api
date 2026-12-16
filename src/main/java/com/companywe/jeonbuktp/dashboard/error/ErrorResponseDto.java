package com.companywe.jeonbuktp.dashboard.error;

import lombok.Getter;

@Getter
public class ErrorResponseDto {
    private final String code;
    private final String ko;
    private final String en;

    public ErrorResponseDto(ErrorCode errorCode) {
        this.code = errorCode.getCode();
        this.ko = errorCode.getKo();
        this.en = errorCode.getEn();
    }
}
