package com.firstgrab.domain.order.service;

import com.firstgrab.domain.order.entity.FailureReason;
import com.firstgrab.domain.order.message.OrderRequested;
import com.firstgrab.domain.stock.ReleaseScope;
import com.firstgrab.domain.stock.repository.StockRepository;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;

import java.time.Clock;
import java.time.Instant;
import java.time.LocalDateTime;
import java.time.ZoneId;

import static org.assertj.core.api.Assertions.assertThatCode;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;
import static org.mockito.Mockito.doThrow;

@ExtendWith(MockitoExtension.class)
class OrderCompensationServiceTest {

    private static final Instant NOW = Instant.parse("2026-12-11T00:00:00Z");
    private static final ZoneId ZONE = ZoneId.of("Asia/Seoul");
    private static final OrderRequested MESSAGE = new OrderRequested("order-1", 1L, 10L, 2);

    @Mock
    private StockRepository stockRepository;

    @Mock
    private OrderService orderService;

    private OrderCompensationService orderCompensationService;

    @BeforeEach
    void setUp() {
        orderCompensationService = new OrderCompensationService(
                stockRepository, orderService, Clock.fixed(NOW, ZONE));
    }

    @Test
    @DisplayName("한도 초과는 재고와 구매 수량 복원 후 보상 완료 기록")
    void compensateLimitExceeded() {
        when(stockRepository.release(1L, "order-1", ReleaseScope.STOCK_BOUGHT, NOW)).thenReturn(true);

        orderCompensationService.compensate(MESSAGE, FailureReason.LIMIT_EXCEEDED);

        verify(orderService).markCompensated("order-1", LocalDateTime.ofInstant(NOW, ZONE));
        verify(stockRepository).release(1L, "order-1", ReleaseScope.STOCK_BOUGHT, NOW);
    }

    @Test
    @DisplayName("재고 부족은 구매 수량만 복원")
    void compensateSoldOut() {
        when(stockRepository.release(1L, "order-1", ReleaseScope.BOUGHT_ONLY, NOW))
                .thenReturn(true);

        orderCompensationService.compensate(MESSAGE, FailureReason.SOLD_OUT);

        verify(orderService).markCompensated("order-1", LocalDateTime.ofInstant(NOW, ZONE));
        verify(stockRepository).release(1L, "order-1", ReleaseScope.BOUGHT_ONLY, NOW);
    }

    @Test
    @DisplayName("이미 복원된 예약도 보상 완료 기록")
    void compensateAlreadyReleased() {
        when(stockRepository.release(1L, "order-1", ReleaseScope.BOUGHT_ONLY, NOW))
                .thenReturn(false);

        orderCompensationService.compensate(MESSAGE, FailureReason.SOLD_OUT);

        verify(orderService).markCompensated("order-1", LocalDateTime.ofInstant(NOW, ZONE));
    }

    @Test
    @DisplayName("Redis 복원 실패 시 예외 없이 보상 완료 미기록")
    void compensateReleaseFailure() {
        when(stockRepository.release(1L, "order-1", ReleaseScope.BOUGHT_ONLY, NOW))
                .thenThrow(new RuntimeException("redis down"));

        assertThatCode(() -> orderCompensationService.compensate(MESSAGE, FailureReason.SOLD_OUT))
                .doesNotThrowAnyException();
        verify(orderService, never()).markCompensated(anyString(), any());
    }

    @Test
    @DisplayName("보상 완료 기록 실패 시 예외 없음")
    void compensateMarkFailure() {
        when(stockRepository.release(1L, "order-1", ReleaseScope.BOUGHT_ONLY, NOW)).thenReturn(true);
        doThrow(new RuntimeException("db down"))
                .when(orderService).markCompensated(anyString(), any());

        assertThatCode(() -> orderCompensationService.compensate(MESSAGE, FailureReason.SOLD_OUT))
                .doesNotThrowAnyException();
    }
}