package com.companywe.jeonbuktp.dashboard.error;

import lombok.Getter;
import lombok.RequiredArgsConstructor;

/** 오류 코드와 문구. 이 서버는 CEMS DB 를 읽기만 하므로 문구를 코드에 둔다 */
@Getter
@RequiredArgsConstructor
public enum ErrorCode {

    INVALID_PARAMETER("E400", "요청이 올바르지 않습니다.", "Invalid request."),
    SERVER_ERROR("E500", "서버에서 값을 가져오지 못했습니다.", "Failed to load data.");

    private final String code;
    private final String ko;
    private final String en;
}
