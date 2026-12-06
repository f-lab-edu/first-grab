package com.firstgrab.global.response;

import lombok.Getter;

@Getter
public class ApiResponse<T> {

    public static final String SIGNUP_SUCCESS = "회원가입이 완료되었습니다.";
    public static final String LOGIN_SUCCESS = "로그인이 완료되었습니다.";
    public static final String REISSUE_SUCCESS = "토큰이 재발급되었습니다.";
    public static final String LOGOUT_SUCCESS = "로그아웃이 완료되었습니다.";
    public static final String QUEUE_ENTER_SUCCESS = "대기열에 진입했습니다.";
    public static final String QUEUE_POSITION_SUCCESS = "대기 순번 조회가 완료되었습니다.";
    public static final String EVENT_REGISTER_SUCCESS = "이벤트가 등록되었습니다.";
    public static final String ORDER_ACCEPTED = "주문이 접수되었습니다.";

    private int status;
    private String message;
    private T data;

    public static <T> ApiResponse<T> of(int status, String message, T data) {
        ApiResponse<T> response = new ApiResponse<>();
        response.status = status;
        response.message = message;
        response.data = data;
        return response;
    }
}
