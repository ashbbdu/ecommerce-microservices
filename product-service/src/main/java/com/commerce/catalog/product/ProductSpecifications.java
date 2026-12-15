package com.commerce.catalog.product;

import org.springframework.data.jpa.domain.Specification;

import java.math.BigDecimal;

public final class ProductSpecifications {
    private ProductSpecifications () {};

    public static Specification<ProductEntity> hasCategory (String categoryName) {
        if (categoryName == null || categoryName.isBlank()) {
            return null;
        }
        return ((root, query, criteriaBuilder) ->
                    criteriaBuilder.equal(
                            root.get("category").get("name"),
                            categoryName
                    )
                );
    }

    public static Specification<ProductEntity> priceAtLeast (BigDecimal min) {
        if (min == null) {
            return null;
        }
        return (root, query, criteriaBuilder) ->
                criteriaBuilder.greaterThanOrEqualTo(
                        root.get("price"),
                        min
                );
    }

    public static Specification<ProductEntity> priceAtMost (BigDecimal max) {
        if (max == null) {
            return null;
        }
        return (root, query, criteriaBuilder) ->
                criteriaBuilder.lessThanOrEqualTo(
                        root.get("price"),
                        max
                );
    }

    public static Specification<ProductEntity> nameContains(String q) {
        if (q == null || q.isBlank()) {
            return null;
        }
        return (root, query, criteriaBuilder) ->
                criteriaBuilder.like(
                        criteriaBuilder.lower(root.get("name")),
                        "%" + q.toLowerCase() + "%"
                );
    }

}
