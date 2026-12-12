package com.firstgrab.domain.order.service;

import com.firstgrab.domain.event.entity.Event;
import com.firstgrab.domain.event.repository.EventRepository;
import com.firstgrab.domain.order.entity.FailureReason;
import com.firstgrab.domain.order.entity.Order;
import com.firstgrab.domain.order.entity.OrderStatus;
import com.firstgrab.domain.order.message.OrderRequested;
import com.firstgrab.domain.order.repository.OrderRepository;
import com.firstgrab.global.exception.InvalidOrderMessageException;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.ArgumentCaptor;
import org.mockito.Captor;
import org.mockito.InjectMocks;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;

import java.time.LocalDateTime;
import java.util.Optional;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatCode;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyInt;
import static org.mockito.ArgumentMatchers.anyLong;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.when;

@ExtendWith(MockitoExtension.class)
class OrderServiceTest {

    private static final String ORDER_ID = "order-1";
    private static final Long EVENT_ID = 1L;
    private static final Long USER_ID = 1L;
    private static final int QUANTITY = 2;
    private static final int PER_USER_LIMIT = 3;

    @Mock
    private OrderRepository orderRepository;

    @Mock
    private EventRepository eventRepository;

    @InjectMocks
    private OrderService orderService;

    @Captor
    private ArgumentCaptor<Order> orderCaptor;

    @Test
    @DisplayName("주문 저장 성공")
    void placeOrderSuccess() {
        OrderRequested message = new OrderRequested(ORDER_ID, EVENT_ID, USER_ID, QUANTITY);
        when(orderRepository.existsByOrderId(ORDER_ID)).thenReturn(false);
        when(eventRepository.findByIdAndDeletedAtIsNull(EVENT_ID)).thenReturn(Optional.of(event()));
        when(orderRepository.sumQuantity(eq(EVENT_ID), eq(USER_ID), any())).thenReturn(0L);
        when(eventRepository.increaseSoldIfAvailable(EVENT_ID, QUANTITY)).thenReturn(1);

        OrderResult result = orderService.placeOrder(message);

        assertThat(result).isEqualTo(OrderResult.PENDING);
        verify(orderRepository).save(orderCaptor.capture());
        assertThat(orderCaptor.getValue().getStatus()).isEqualTo(OrderStatus.PENDING);
    }

    @Test
    @DisplayName("재고 부족 시 실패 저장")
    void placeOrderSoldOut() {
        OrderRequested message = new OrderRequested(ORDER_ID, EVENT_ID, USER_ID, QUANTITY);
        when(orderRepository.existsByOrderId(ORDER_ID)).thenReturn(false);
        when(eventRepository.findByIdAndDeletedAtIsNull(EVENT_ID)).thenReturn(Optional.of(event()));
        when(orderRepository.sumQuantity(eq(EVENT_ID), eq(USER_ID), any())).thenReturn(0L);
        when(eventRepository.increaseSoldIfAvailable(EVENT_ID, QUANTITY)).thenReturn(0);

        OrderResult result = orderService.placeOrder(message);

        assertThat(result).isEqualTo(OrderResult.failed(FailureReason.SOLD_OUT));
        verify(orderRepository).save(orderCaptor.capture());
        assertThat(orderCaptor.getValue().getStatus()).isEqualTo(OrderStatus.FAILED);
        assertThat(orderCaptor.getValue().getFailureReason()).isEqualTo(FailureReason.SOLD_OUT);
    }

    @Test
    @DisplayName("이미 저장된 주문")
    void placeOrderDuplicate() {
        OrderRequested message = new OrderRequested(ORDER_ID, EVENT_ID, USER_ID, QUANTITY);
        when(orderRepository.existsByOrderId(ORDER_ID)).thenReturn(true);

        OrderResult result = orderService.placeOrder(message);

        assertThat(result).isEqualTo(OrderResult.DUPLICATE);
        verify(eventRepository, never()).increaseSoldIfAvailable(anyLong(), anyInt());
        verify(orderRepository, never()).save(any(Order.class));
    }

    @Test
    @DisplayName("수량이 0 이하면 예외")
    void placeOrderInvalidQuantity() {
        OrderRequested message = new OrderRequested(ORDER_ID, EVENT_ID, USER_ID, 0);

        assertThatThrownBy(() -> orderService.placeOrder(message))
                .isInstanceOf(InvalidOrderMessageException.class);
        verifyNoInteractions(orderRepository, eventRepository);
    }

    @Test
    @DisplayName("이벤트가 없거나 삭제되면 실패 저장")
    void placeOrderEventNotFound() {
        OrderRequested message = new OrderRequested(ORDER_ID, EVENT_ID, USER_ID, QUANTITY);
        when(orderRepository.existsByOrderId(ORDER_ID)).thenReturn(false);
        when(eventRepository.findByIdAndDeletedAtIsNull(EVENT_ID)).thenReturn(Optional.empty());

        OrderResult result = orderService.placeOrder(message);

        assertThat(result).isEqualTo(OrderResult.failed(FailureReason.EVENT_NOT_FOUND));
        verify(eventRepository, never()).increaseSoldIfAvailable(anyLong(), anyInt());
        verify(orderRepository).save(orderCaptor.capture());
        assertThat(orderCaptor.getValue().getStatus()).isEqualTo(OrderStatus.FAILED);
        assertThat(orderCaptor.getValue().getFailureReason()).isEqualTo(FailureReason.EVENT_NOT_FOUND);
    }

    @Test
    @DisplayName("1인 한도 초과 시 실패 저장")
    void placeOrderLimitExceeded() {
        OrderRequested message = new OrderRequested(ORDER_ID, EVENT_ID, USER_ID, QUANTITY);
        when(orderRepository.existsByOrderId(ORDER_ID)).thenReturn(false);
        when(eventRepository.findByIdAndDeletedAtIsNull(EVENT_ID)).thenReturn(Optional.of(event()));
        when(orderRepository.sumQuantity(eq(EVENT_ID), eq(USER_ID), any())).thenReturn(2L);

        OrderResult result = orderService.placeOrder(message);

        assertThat(result).isEqualTo(OrderResult.failed(FailureReason.LIMIT_EXCEEDED));
        verify(eventRepository, never()).increaseSoldIfAvailable(anyLong(), anyInt());
        verify(orderRepository).save(orderCaptor.capture());
        assertThat(orderCaptor.getValue().getStatus()).isEqualTo(OrderStatus.FAILED);
        assertThat(orderCaptor.getValue().getFailureReason()).isEqualTo(FailureReason.LIMIT_EXCEEDED);
    }

    @Test
    @DisplayName("1인 한도까지는 주문 저장")
    void placeOrderUpToLimit() {
        OrderRequested message = new OrderRequested(ORDER_ID, EVENT_ID, USER_ID, QUANTITY);
        when(orderRepository.existsByOrderId(ORDER_ID)).thenReturn(false);
        when(eventRepository.findByIdAndDeletedAtIsNull(EVENT_ID)).thenReturn(Optional.of(event()));
        when(orderRepository.sumQuantity(eq(EVENT_ID), eq(USER_ID), any())).thenReturn(1L);
        when(eventRepository.increaseSoldIfAvailable(EVENT_ID, QUANTITY)).thenReturn(1);

        OrderResult result = orderService.placeOrder(message);

        assertThat(result).isEqualTo(OrderResult.PENDING);
        verify(orderRepository).save(orderCaptor.capture());
        assertThat(orderCaptor.getValue().getStatus()).isEqualTo(OrderStatus.PENDING);
    }

    @Test
    @DisplayName("보상 완료 시각 기록")
    void markCompensated() {
        Order order = Order.failed(ORDER_ID, EVENT_ID, USER_ID, QUANTITY, FailureReason.SOLD_OUT);
        LocalDateTime compensatedAt = LocalDateTime.of(2026, 12, 11, 9, 0);
        when(orderRepository.findByOrderId(ORDER_ID)).thenReturn(Optional.of(order));

        orderService.markCompensated(ORDER_ID, compensatedAt);

        assertThat(order.getCompensatedAt()).isEqualTo(compensatedAt);
    }

    @Test
    @DisplayName("보상 대상 주문이 없으면 예외 없음")
    void markCompensatedNotFound() {
        when(orderRepository.findByOrderId(ORDER_ID)).thenReturn(Optional.empty());

        assertThatCode(() -> orderService.markCompensated(ORDER_ID, LocalDateTime.now()))
                .doesNotThrowAnyException();
    }

    private Event event() {
        LocalDateTime now = LocalDateTime.now();
        return Event.createEvent("event", 1000L, 100, PER_USER_LIMIT,
                now.plusHours(1), now.plusHours(2), now);
    }
}
