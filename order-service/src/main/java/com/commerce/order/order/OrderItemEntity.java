package com.commerce.order.order;

import com.commerce.order.common.BaseEntity;
import jakarta.persistence.*;
import lombok.Getter;
import lombok.NoArgsConstructor;
import lombok.Setter;

import java.math.BigDecimal;
import java.math.BigInteger;

@Entity
@Table(name = "order_items")
@Getter
@Setter
@NoArgsConstructor
public class OrderItemEntity extends BaseEntity {

    @Column(name = "product_id" , nullable = false)
    private Long productId;

    @Column(name = "product_name" , nullable = false , length = 255)
    private String productName;

    @Column(name = "quantity" , nullable = false)
    private Integer quantity;

    @Column(name = "unit_price" , nullable = false , precision = 10 , scale = 2)
    private BigDecimal unitPrice;

    @Column(name = "subtotal" , nullable = false , precision = 12 , scale = 2)
    private BigDecimal subTotal;

    @ManyToOne(fetch = FetchType.LAZY)
    @JoinColumn(name = "order_id" , nullable = false , updatable = false)
    private OrderEntity order;
}
