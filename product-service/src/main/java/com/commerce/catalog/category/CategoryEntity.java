package com.commerce.catalog.category;

import com.commerce.catalog.common.BaseEntity;
import com.commerce.catalog.product.ProductEntity;
import jakarta.persistence.*;
import lombok.*;

import java.util.ArrayList;
import java.util.List;

@Entity
@Table(name = "categories")
@Getter
@Builder
@AllArgsConstructor(access = AccessLevel.PRIVATE)
@NoArgsConstructor(access = AccessLevel.PROTECTED)
public class CategoryEntity extends BaseEntity {
    @Column(nullable = false , unique = true , length = 100)
    private String name;
    @Column(length = 500)
    private String description;

    @OneToMany(mappedBy = "category")
    private final List<ProductEntity> products = new ArrayList<>();

}
