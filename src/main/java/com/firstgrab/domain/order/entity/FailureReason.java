package com.firstgrab.domain.order.entity;

import com.firstgrab.domain.stock.ReleaseScope;
import lombok.Getter;
import lombok.RequiredArgsConstructor;

@Getter
@RequiredArgsConstructor
public enum FailureReason {
    LIMIT_EXCEEDED(ReleaseScope.STOCK_BOUGHT),
    SOLD_OUT(ReleaseScope.BOUGHT_ONLY),
    EVENT_NOT_FOUND(ReleaseScope.BOUGHT_ONLY);

    private final ReleaseScope releaseScope;
}
