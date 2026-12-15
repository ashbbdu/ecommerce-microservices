package com.commerce.catalog.product.dto.request;

import jakarta.validation.constraints.NotNull;

import java.math.BigDecimal;

public record ProductFilterRequest (
         String categoryName,
         BigDecimal minPrice,
         BigDecimal maxPrice,
         String q
) {
}
