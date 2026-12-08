package com.firstgrab.global.exception;

public class OrderPublishUnknownException extends RuntimeException {

    public OrderPublishUnknownException(String orderId, Throwable cause) {
        super("주문 메시지 발행 결과를 알 수 없습니다. orderId=" + orderId, cause);
    }
}
