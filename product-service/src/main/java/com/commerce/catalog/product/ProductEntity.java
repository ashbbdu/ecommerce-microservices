package com.commerce.catalog.product;

import com.commerce.catalog.category.CategoryEntity;
import com.commerce.catalog.common.BaseEntity;
import jakarta.persistence.*;
import lombok.*;

import java.math.BigDecimal;

@Entity
@Table(name = "products")
@Getter
@Builder
@AllArgsConstructor(access = AccessLevel.PRIVATE)
@NoArgsConstructor(access = AccessLevel.PROTECTED)
public class ProductEntity extends BaseEntity {
    @Column(name = "name" , nullable = false , length = 255 , unique = true)
    private String name;
    @Column(name = "description" , columnDefinition = "TEXT")
    private String description;
//    precision = 10 → Maximum total number of digits.
//    scale = 2 → Maximum number of digits after the decimal point.
//    99999999.99
    @Column(name = "price", nullable = false, precision = 10, scale = 2)
    private BigDecimal price;
//    @Column(name = "category", nullable = false, length = 100)
//    private String category;

    @ManyToOne(fetch = FetchType.LAZY , optional = false)
    @JoinColumn(name = "category_id" , nullable = false)
    private CategoryEntity category;
}
