package com.firstgrab.domain.stock;

import lombok.Getter;
import lombok.RequiredArgsConstructor;

@Getter
@RequiredArgsConstructor
public enum ReleaseScope {

    STOCK_BOUGHT_TICKET(true, true),
    STOCK_BOUGHT(true, false),
    BOUGHT_ONLY(false, false);

    private final boolean restoreStock;
    private final boolean restoreTicket;
}
