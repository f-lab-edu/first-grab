package com.firstgrab.domain.order.controller.dto;

import jakarta.validation.constraints.Positive;

public record OrderRequestDTO(@Positive int quantity) {
}
