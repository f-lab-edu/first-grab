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
import com.firstgrab.global.exception.ForbiddenException;
import com.firstgrab.global.exception.NotFoundException;
import com.firstgrab.global.exception.OrderPublishUnknownException;
import com.firstgrab.global.exception.ServiceUnavailableException;
import org.apache.kafka.common.errors.SerializationException;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.ArgumentCaptor;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;

import java.time.Clock;
import java.time.Instant;
import java.time.LocalDateTime;
import java.time.ZoneId;
import java.util.Optional;

import static com.firstgrab.domain.stock.ReleaseScope.STOCK_BOUGHT_TICKET;
import static com.firstgrab.global.exception.ErrorMessage.EVENT_NOT_FOUND;
import static com.firstgrab.global.exception.ErrorMessage.EVENT_NOT_OPEN;
import static com.firstgrab.global.exception.ErrorMessage.LIMIT_EXCEEDED;
import static com.firstgrab.global.exception.ErrorMessage.NOT_ADMITTED;
import static com.firstgrab.global.exception.ErrorMessage.SOLD_OUT;
import static com.firstgrab.global.exception.ErrorMessage.STOCK_NOT_FOUND;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.doThrow;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.when;

@ExtendWith(MockitoExtension.class)
class OrderRequestServiceTest {

    private static final Long EVENT_ID = 1L;
    private static final Long USER_ID = 1L;
    private static final int QUANTITY = 2;
    private static final int PER_USER_LIMIT = 4;

    private static final ZoneId ZONE = ZoneId.of("Asia/Seoul");
    private static final LocalDateTime NOW = LocalDateTime.of(2026, 10, 10, 10, 30);
    private static final Instant NOW_INSTANT = NOW.atZone(ZONE).toInstant();

    private static final LocalDateTime OPEN_START_AT = NOW.minusMinutes(30);
    private static final LocalDateTime OPEN_END_AT = NOW.plusHours(1);
    private static final Instant EXPIRE_AT = OPEN_END_AT.plusHours(1).atZone(ZONE).toInstant();

    @Mock
    private EventRepository eventRepository;

    @Mock
    private StockRepository stockRepository;

    @Mock
    private OrderRequestProducer orderRequestProducer;

    private OrderRequestService orderRequestService;

    @BeforeEach
    void setUp() {
        Clock clock = Clock.fixed(NOW_INSTANT, ZONE);
        orderRequestService = new OrderRequestService(
                clock, eventRepository, stockRepository, orderRequestProducer);
    }

    @Test
    @DisplayName("주문 요청 성공")
    void requestSuccess() {
        givenOpenEvent();
        givenReserveResult(OrderReserveResult.SUCCESS);

        String orderId = orderRequestService.request(EVENT_ID, USER_ID, QUANTITY);

        verify(stockRepository).reserve(
                new OrderReservation(orderId, EVENT_ID, USER_ID, QUANTITY, PER_USER_LIMIT),
                NOW_INSTANT, EXPIRE_AT);
        verify(orderRequestProducer).send(new OrderRequested(orderId, EVENT_ID, USER_ID, QUANTITY));
    }

    @Test
    @DisplayName("존재하지 않는 이벤트면 실패")
    void requestEventNotFound() {
        when(eventRepository.findByIdAndDeletedAtIsNull(EVENT_ID)).thenReturn(Optional.empty());

        assertThatThrownBy(() -> orderRequestService.request(EVENT_ID, USER_ID, QUANTITY))
                .isInstanceOf(NotFoundException.class)
                .hasMessage(EVENT_NOT_FOUND);

        verifyNoInteractions(stockRepository, orderRequestProducer);
    }

    @Test
    @DisplayName("진행 중이 아닌 이벤트면 실패")
    void requestEventNotOpen() {
        when(eventRepository.findByIdAndDeletedAtIsNull(EVENT_ID))
                .thenReturn(Optional.of(notOpenEvent()));

        assertThatThrownBy(() -> orderRequestService.request(EVENT_ID, USER_ID, QUANTITY))
                .isInstanceOf(BadRequestException.class)
                .hasMessage(EVENT_NOT_OPEN);

        verifyNoInteractions(stockRepository, orderRequestProducer);
    }

    @Test
    @DisplayName("입장하지 않았으면 실패")
    void requestNotAdmitted() {
        givenOpenEvent();
        givenReserveResult(OrderReserveResult.NOT_ADMITTED);

        assertThatThrownBy(() -> orderRequestService.request(EVENT_ID, USER_ID, QUANTITY))
                .isInstanceOf(ForbiddenException.class)
                .hasMessage(NOT_ADMITTED);

        verifyNoInteractions(orderRequestProducer);
    }

    @Test
    @DisplayName("재고가 부족하면 실패")
    void requestSoldOut() {
        givenOpenEvent();
        givenReserveResult(OrderReserveResult.SOLD_OUT);

        assertThatThrownBy(() -> orderRequestService.request(EVENT_ID, USER_ID, QUANTITY))
                .isInstanceOf(ConflictException.class)
                .hasMessage(SOLD_OUT);

        verifyNoInteractions(orderRequestProducer);
    }

    @Test
    @DisplayName("1인 한도를 초과하면 실패")
    void requestLimitExceeded() {
        givenOpenEvent();
        givenReserveResult(OrderReserveResult.LIMIT_EXCEEDED);

        assertThatThrownBy(() -> orderRequestService.request(EVENT_ID, USER_ID, QUANTITY))
                .isInstanceOf(ConflictException.class)
                .hasMessage(LIMIT_EXCEEDED);

        verifyNoInteractions(orderRequestProducer);
    }

    @Test
    @DisplayName("재고 키가 없으면 실패")
    void requestStockNotFound() {
        givenOpenEvent();
        givenReserveResult(OrderReserveResult.STOCK_NOT_FOUND);

        assertThatThrownBy(() -> orderRequestService.request(EVENT_ID, USER_ID, QUANTITY))
                .isInstanceOf(ServiceUnavailableException.class)
                .hasMessage(STOCK_NOT_FOUND);

        verifyNoInteractions(orderRequestProducer);
    }

    @Test
    @DisplayName("주문 ID가 중복되면 실패")
    void requestDuplicateOrderId() {
        givenOpenEvent();
        givenReserveResult(OrderReserveResult.DUPLICATE_ORDER_ID);

        assertThatThrownBy(() -> orderRequestService.request(EVENT_ID, USER_ID, QUANTITY))
                .isInstanceOf(IllegalStateException.class);

        verifyNoInteractions(orderRequestProducer);
    }

    @Test
    @DisplayName("발행 결과를 모르면 주문 ID 반환")
    void requestPublishUnknown() {
        givenOpenEvent();
        givenReserveResult(OrderReserveResult.SUCCESS);
        doThrow(new OrderPublishUnknownException("order-id", new RuntimeException("broker timeout")))
                .when(orderRequestProducer).send(any(OrderRequested.class));

        String orderId = orderRequestService.request(EVENT_ID, USER_ID, QUANTITY);

        verify(orderRequestProducer).send(new OrderRequested(orderId, EVENT_ID, USER_ID, QUANTITY));
        verify(stockRepository, never()).release(any(), any(), any(), any());
    }

    @Test
    @DisplayName("직렬화 실패 시 예약 보상 후 예외 전파")
    void requestSerializationFailed() {
        givenOpenEvent();
        givenReserveResult(OrderReserveResult.SUCCESS);
        SerializationException exception = givenSerializationFailure();
        when(stockRepository.release(any(), any(), any(), any())).thenReturn(true);

        assertThatThrownBy(() -> orderRequestService.request(EVENT_ID, USER_ID, QUANTITY))
                .isSameAs(exception);

        verifyReleased();
    }

    @Test
    @DisplayName("보상할 예약이 없어도 직렬화 예외 전파")
    void requestFailNotReleased() {
        givenOpenEvent();
        givenReserveResult(OrderReserveResult.SUCCESS);
        SerializationException exception = givenSerializationFailure();
        when(stockRepository.release(any(), any(), any(), any())).thenReturn(false);

        assertThatThrownBy(() -> orderRequestService.request(EVENT_ID, USER_ID, QUANTITY))
                .isSameAs(exception);

        verifyReleased();
    }

    @Test
    @DisplayName("보상이 실패해도 직렬화 예외 전파")
    void requestCompensationFailed() {
        givenOpenEvent();
        givenReserveResult(OrderReserveResult.SUCCESS);
        SerializationException exception = givenSerializationFailure();
        when(stockRepository.release(any(), any(), any(), any()))
                .thenThrow(new RuntimeException("redis"));

        assertThatThrownBy(() -> orderRequestService.request(EVENT_ID, USER_ID, QUANTITY))
                .isSameAs(exception);

        verifyReleased();
    }

    private Event openEvent() {
        return Event.createEvent("이벤트", 10_000L, 100, PER_USER_LIMIT,
                OPEN_START_AT, OPEN_END_AT, OPEN_START_AT);
    }

    private Event notOpenEvent() {
        return Event.createEvent("이벤트", 10_000L, 100, PER_USER_LIMIT,
                NOW.plusHours(1), NOW.plusHours(2), NOW);
    }

    private void givenOpenEvent() {
        when(eventRepository.findByIdAndDeletedAtIsNull(EVENT_ID))
                .thenReturn(Optional.of(openEvent()));
    }

    private void givenReserveResult(OrderReserveResult result) {
        when(stockRepository.reserve(any(OrderReservation.class),
                any(Instant.class), any(Instant.class)))
                .thenReturn(result);
    }

    private SerializationException givenSerializationFailure() {
        SerializationException exception = new SerializationException("invalid");
        doThrow(exception).when(orderRequestProducer).send(any(OrderRequested.class));
        return exception;
    }

    private void verifyReleased() {
        ArgumentCaptor<OrderRequested> captor = ArgumentCaptor.forClass(OrderRequested.class);
        verify(orderRequestProducer).send(captor.capture());
        verify(stockRepository).release(EVENT_ID, captor.getValue().orderId(), STOCK_BOUGHT_TICKET, NOW_INSTANT);
    }
}