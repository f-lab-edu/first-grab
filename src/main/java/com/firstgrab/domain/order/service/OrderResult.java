package com.firstgrab.domain.order.service;

import com.firstgrab.domain.order.entity.FailureReason;

public record OrderResult(Status status, FailureReason failureReason) {

    public static final OrderResult PENDING = new OrderResult(Status.PENDING, null);
    public static final OrderResult DUPLICATE = new OrderResult(Status.DUPLICATE, null);

    public static OrderResult failed(FailureReason failureReason) {
        return new OrderResult(Status.FAILED, failureReason);
    }

    public boolean isFailed() {
        return status == Status.FAILED;
    }

    public enum Status {
        PENDING,
        FAILED,
        DUPLICATE
    }
}
