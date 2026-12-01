package com.firstgrab.global.exception;

public class ErrorMessage {

    public static final String DUPLICATE_EMAIL = "중복된 이메일입니다.";
    public static final String DUPLICATE_DATA = "이미 존재하는 데이터입니다.";
    public static final String INTERNAL_SERVER_ERROR = "서버 오류가 발생했습니다.";
    public static final String INVALID_LOGIN = "이메일 또는 비밀번호가 올바르지 않습니다.";
    public static final String UNAUTHORIZED_ACCESS = "인증이 필요합니다.";
    public static final String FORBIDDEN = "권한이 없습니다.";
    public static final String INVALID_REFRESH_TOKEN = "유효하지 않은 Refresh Token 입니다.";
    public static final String INVALID_EVENT_PERIOD = "이벤트 종료 시간은 시작 시간보다 이후여야 합니다.";
    public static final String EVENT_NOT_FOUND = "존재하지 않는 이벤트입니다.";
    public static final String EVENT_NOT_OPEN = "진행 중이지 않습니다.";
    public static final String NOT_IN_QUEUE = "대기열에 진입하지 않은 사용자입니다.";
    public static final String INVALID_EVENT_START_AT = "이벤트 시작 시간은 현재 이후여야 합니다.";
    public static final String NOT_ADMITTED = "입장하지 않았거나 입장 시간이 만료되었습니다.";
    public static final String SOLD_OUT = "재고가 부족합니다.";
    public static final String LIMIT_EXCEEDED = "1인 구매 한도를 초과했습니다.";
    public static final String STOCK_NOT_FOUND = "일시적으로 주문할 수 없습니다. 잠시 후 다시 시도해주세요.";
}
