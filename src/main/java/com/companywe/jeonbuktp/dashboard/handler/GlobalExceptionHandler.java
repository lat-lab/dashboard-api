package com.companywe.jeonbuktp.dashboard.handler;

import com.companywe.jeonbuktp.dashboard.error.ErrorCode;
import com.companywe.jeonbuktp.dashboard.error.ErrorResponseDto;
import com.companywe.xergy.commons.ResponseDto;
import com.companywe.xergy.commons.ResponseUtil;
import jakarta.servlet.http.HttpServletResponse;
import lombok.extern.slf4j.Slf4j;
import org.springframework.http.ResponseEntity;
import org.springframework.web.HttpRequestMethodNotSupportedException;
import org.springframework.web.bind.annotation.ExceptionHandler;
import org.springframework.web.bind.annotation.RestControllerAdvice;

@Slf4j
@RestControllerAdvice
public class GlobalExceptionHandler {

    // 조회가 아닌 요청
    @ExceptionHandler(HttpRequestMethodNotSupportedException.class)
    public ResponseEntity<ResponseDto> handleBadRequest(Exception e) {
        return ResponseUtil.ERROR(HttpServletResponse.SC_BAD_REQUEST, new ErrorResponseDto(ErrorCode.INVALID_PARAMETER));
    }

    // DB 접속 정보 같은 내부 내용이 화면으로 나가지 않게, 자세한 원인은 로그에만 남긴다
    @ExceptionHandler(Exception.class)
    public ResponseEntity<ResponseDto> handleException(Exception e) {
        log.error("[dashboard] 처리 중 오류", e);
        return ResponseUtil.ERROR(HttpServletResponse.SC_INTERNAL_SERVER_ERROR, new ErrorResponseDto(ErrorCode.SERVER_ERROR));
    }
}
