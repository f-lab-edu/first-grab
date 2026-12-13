package com.firstgrab.domain.order.service;

import com.firstgrab.domain.order.entity.FailureReason;
import com.firstgrab.domain.order.message.OrderRequested;
import com.firstgrab.domain.stock.repository.StockRepository;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.stereotype.Service;

import java.time.Clock;
import java.time.Instant;
import java.time.LocalDateTime;

@Slf4j
@RequiredArgsConstructor
@Service
public class OrderCompensationService {

    private final StockRepository stockRepository;
    private final OrderService orderService;
    private final Clock clock;

    public void compensate(OrderRequested message, FailureReason reason) {
        try {
            boolean released = stockRepository.release(
                    message.eventId(), message.orderId(),
                    reason.getReleaseScope(), Instant.now(clock));
            if (!released) {
                log.warn("Order reservation already released, orderId={}, eventId={}",
                        message.orderId(), message.eventId());
            }
            orderService.markCompensated(message.orderId(), LocalDateTime.now(clock));
        } catch (RuntimeException e) {
            log.error("Order compensation failed, orderId={}, eventId={}, userId={}, quantity={}, reason={}",
                    message.orderId(), message.eventId(), message.userId(), message.quantity(), reason, e);
        }
    }
}
