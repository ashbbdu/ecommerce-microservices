package com.commerce.catalog.product;

import com.commerce.catalog.category.CategoryEntity;
import com.commerce.catalog.product.dto.request.CreateProductRequest;
import com.commerce.catalog.product.dto.response.ProductResponse;
import org.springframework.stereotype.Component;

@Component
public class ProductMapper {
    public ProductEntity toEntity (CreateProductRequest request , CategoryEntity category) {
        return ProductEntity.builder()
                .name(request.name())
                .description(request.description())
                .price(request.price())
                .category(category)
                .build();
    }

    public ProductResponse toResponse (ProductEntity entity) {
        return new ProductResponse(
                entity.getId(),
                entity.getName(),
                entity.getDescription(),
                entity.getPrice(),
                entity.getCategory().getId(),
                entity.getCategory().getName(),
                entity.getCreatedAt(),
                entity.getUpdatedAt()
        );
    }
}
