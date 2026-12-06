package com.firstgrab.domain.order.controller;

import com.firstgrab.domain.order.controller.dto.OrderRequestDTO;
import com.firstgrab.domain.order.controller.dto.OrderResponseDTO;
import com.firstgrab.domain.order.service.OrderRequestService;
import com.firstgrab.global.response.ApiResponse;
import jakarta.validation.Valid;
import lombok.RequiredArgsConstructor;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

@RequiredArgsConstructor
@RestController
@RequestMapping("/api/events/{eventId}/orders")
public class OrderController {

    private final OrderRequestService orderRequestService;

    @PostMapping
    public ResponseEntity<ApiResponse<OrderResponseDTO>> request(
            @PathVariable Long eventId,
            @AuthenticationPrincipal Long userId,
            @Valid @RequestBody OrderRequestDTO request) {
        String orderId = orderRequestService.request(eventId, userId, request.quantity());
        return ResponseEntity.status(HttpStatus.ACCEPTED)
                .body(ApiResponse.of(HttpStatus.ACCEPTED.value(), ApiResponse.ORDER_ACCEPTED,
                        new OrderResponseDTO(orderId)));
    }
}
