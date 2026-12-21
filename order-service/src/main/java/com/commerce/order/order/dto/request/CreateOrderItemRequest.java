package com.commerce.order.order.dto.request;

import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Positive;

import java.math.BigDecimal;


//Add validation messages
public record CreateOrderItemRequest (
        @NotNull @Positive Long productId,
        @NotBlank String productName,
        @NotNull @Positive Integer quantity,
        @NotNull @Positive BigDecimal unitPrice
) {
}
