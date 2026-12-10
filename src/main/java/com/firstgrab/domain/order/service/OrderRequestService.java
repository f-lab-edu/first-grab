package com.firstgrab.domain.order.service;

import com.firstgrab.domain.event.entity.Event;
import com.firstgrab.domain.event.repository.EventRepository;
import com.firstgrab.domain.order.message.OrderRequested;
import com.firstgrab.domain.order.producer.OrderRequestProducer;
import com.firstgrab.domain.stock.OrderReservation;
import com.firstgrab.domain.stock.OrderReserveResult;
import com.firstgrab.domain.stock.repository.StockRepository;
import com.firstgrab.global.exception.BadRequestException;
import com.firstgrab.global.exception.ConflictException;
import com.firstgrab.global.exception.ErrorMessage;
import com.firstgrab.global.exception.ForbiddenException;
import com.firstgrab.global.exception.NotFoundException;
import com.firstgrab.global.exception.OrderPublishUnknownException;
import com.firstgrab.global.exception.ServiceUnavailableException;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.apache.kafka.common.errors.SerializationException;
import org.springframework.stereotype.Service;

import java.time.Clock;
import java.time.Duration;
import java.time.Instant;
import java.time.LocalDateTime;
import java.util.UUID;

import static com.firstgrab.domain.stock.OrderReserveResult.SUCCESS;
import static com.firstgrab.domain.stock.ReleaseScope.STOCK_BOUGHT_TICKET;
import static com.firstgrab.global.exception.ErrorMessage.EVENT_NOT_FOUND;
import static com.firstgrab.global.exception.ErrorMessage.EVENT_NOT_OPEN;

@Slf4j
@RequiredArgsConstructor
@Service
public class OrderRequestService {

    private static final Duration ORDER_KEY_TTL_BUFFER = Duration.ofHours(1);

    private final Clock clock;
    private final EventRepository eventRepository;
    private final StockRepository stockRepository;
    private final OrderRequestProducer orderRequestProducer;

    public String request(Long eventId, Long userId, int quantity) {
        Instant now = Instant.now(clock);

        Event event = findEvent(eventId);
        validateOpen(event, now);
        Instant expireAt = calculateExpireAt(event);
        String orderId = UUID.randomUUID().toString();

        OrderReserveResult result = stockRepository.reserve(
                new OrderReservation(orderId, eventId, userId, quantity, event.getPerUserLimit()),
                now, expireAt);
        validateReserved(result, eventId, orderId);

        publish(new OrderRequested(orderId, eventId, userId, quantity));
        return orderId;
    }

    private Event findEvent(Long eventId) {
        return eventRepository.findByIdAndDeletedAtIsNull(eventId)
                .orElseThrow(() -> new NotFoundException(EVENT_NOT_FOUND));
    }

    private void validateOpen(Event event, Instant now) {
        LocalDateTime nowDateTime = LocalDateTime.ofInstant(now, clock.getZone());
        if (!event.isOpen(nowDateTime)) {
            throw new BadRequestException(EVENT_NOT_OPEN);
        }
    }

    private Instant calculateExpireAt(Event event) {
        return event.getEndAt()
                .plus(ORDER_KEY_TTL_BUFFER)
                .atZone(clock.getZone())
                .toInstant();
    }

    private void validateReserved(OrderReserveResult result, Long eventId, String orderId) {
        if (result == SUCCESS) {
            return;
        }
        throw switch (result) {
            case NOT_ADMITTED -> new ForbiddenException(ErrorMessage.NOT_ADMITTED);
            case SOLD_OUT -> new ConflictException(ErrorMessage.SOLD_OUT);
            case LIMIT_EXCEEDED -> new ConflictException(ErrorMessage.LIMIT_EXCEEDED);
            case STOCK_NOT_FOUND -> {
                log.error("Stock key not found for open event, eventId={}, orderId={}", eventId, orderId);
                yield new ServiceUnavailableException(ErrorMessage.STOCK_NOT_FOUND);
            }
            case DUPLICATE_ORDER_ID -> new IllegalStateException(
                    "생성한 주문 ID가 이미 예약되어 있습니다. orderId=" + orderId);
            case SUCCESS -> new IllegalStateException("성공 결과는 위에서 처리되어야 합니다.");
        };
    }

    private void publish(OrderRequested message) {
        try {
            orderRequestProducer.send(message);
        } catch (OrderPublishUnknownException e) {
            log.error("Order publish outcome unknown, orderId={}, eventId={}, userId={}, quantity={}",
                    message.orderId(), message.eventId(), message.userId(), message.quantity(), e);
        } catch (SerializationException e) {
            compensate(message);
            throw e;
        }
    }

    private void compensate(OrderRequested message) {
        try {
            boolean released = stockRepository.release(
                    message.eventId(), message.orderId(), STOCK_BOUGHT_TICKET, Instant.now(clock));
            if (!released) {
                log.warn("Order reservation not released, orderId={}, eventId={}",
                        message.orderId(), message.eventId());
            }
        } catch (RuntimeException e) {
            log.error("Order compensation failed, orderId={}, eventId={}, userId={}, quantity={}",
                    message.orderId(), message.eventId(), message.userId(), message.quantity(), e);
        }
    }
}
