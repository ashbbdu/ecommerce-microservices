package com.commerce.catalog.product.dto.response;

import com.commerce.catalog.category.CategoryEntity;

import java.math.BigDecimal;
import java.time.Instant;

public record ProductResponse (
        Long id,
        String name,
        String description,
        BigDecimal price,
        Long category,
        String categoryName,
        Instant createdAt,
        Instant updatedAt
) {
}
