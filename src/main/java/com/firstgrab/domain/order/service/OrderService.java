package com.firstgrab.domain.order.service;

import com.firstgrab.domain.event.entity.Event;
import com.firstgrab.domain.event.repository.EventRepository;
import com.firstgrab.domain.order.entity.FailureReason;
import com.firstgrab.domain.order.entity.Order;
import com.firstgrab.domain.order.entity.OrderStatus;
import com.firstgrab.domain.order.message.OrderRequested;
import com.firstgrab.domain.order.repository.OrderRepository;
import com.firstgrab.global.exception.InvalidOrderMessageException;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.time.LocalDateTime;
import java.util.List;
import java.util.Optional;

@Slf4j
@RequiredArgsConstructor
@Service
public class OrderService {

    private static final List<OrderStatus> COUNTED_STATUSES =
            List.of(OrderStatus.PENDING, OrderStatus.CONFIRMED);

    private final OrderRepository orderRepository;
    private final EventRepository eventRepository;

    @Transactional
    public OrderResult placeOrder(OrderRequested message) {
        validateQuantity(message.quantity(), message.orderId());

        if (orderRepository.existsByOrderId(message.orderId())) {
            log.info("Duplicate order skipped, orderId={}", message.orderId());
            return OrderResult.DUPLICATE;
        }

        Optional<Event> event = eventRepository.findByIdAndDeletedAtIsNull(message.eventId());
        if (event.isEmpty()) {
            return fail(message, FailureReason.EVENT_NOT_FOUND);
        }

        if (exceedsLimit(event.get(), message)) {
            return fail(message, FailureReason.LIMIT_EXCEEDED);
        }

        if (eventRepository.increaseSoldIfAvailable(message.eventId(),
                message.quantity()) == 0) {
            return fail(message, FailureReason.SOLD_OUT);
        }

        orderRepository.save(Order.pending(
                message.orderId(), message.eventId(),
                message.userId(), message.quantity()));
        return OrderResult.PENDING;
    }

    @Transactional
    public void markCompensated(String orderId, LocalDateTime compensatedAt) {
        orderRepository.findByOrderId(orderId)
                .ifPresentOrElse(
                        order -> order.markCompensated(compensatedAt),
                        () -> log.error("Compensated order not found, orderId={}", orderId));
    }

    private void validateQuantity(int quantity, String orderId) {
        if (quantity <= 0) {
            throw new InvalidOrderMessageException(orderId, quantity);
        }
    }

    private boolean exceedsLimit(Event event, OrderRequested message) {
        long bought = orderRepository.sumQuantity(
                message.eventId(), message.userId(), COUNTED_STATUSES);
        return bought + message.quantity() > event.getPerUserLimit();
    }

    private OrderResult fail(OrderRequested message, FailureReason reason) {
        orderRepository.save(Order.failed(
                message.orderId(), message.eventId(),
                message.userId(), message.quantity(), reason));
        log.warn("Order failed, reason={}, orderId={}, eventId={}, userId={}",
                reason, message.orderId(), message.eventId(), message.userId());
        return OrderResult.failed(reason);
    }
}
