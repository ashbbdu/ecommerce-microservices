package com.commerce.order.order;

import com.commerce.order.common.BaseEntity;
import jakarta.persistence.*;
import lombok.Builder;
import lombok.Getter;
import lombok.NoArgsConstructor;
import lombok.Setter;

import java.math.BigDecimal;
import java.util.ArrayList;
import java.util.List;

@Entity
@Table(name = "orders")
@Getter
@Setter
@NoArgsConstructor
public class OrderEntity extends BaseEntity {

    @Column(name = "user_email" , nullable = false , length = 255)
    private String userEmail;

    @Enumerated(EnumType.STRING)
    @Column(name = "status", nullable = false , length = 50)
    private OrderStatus status = OrderStatus.PENDING;

    @Column(name = "total_amount" , nullable = false , precision = 12 , scale = 2)
    private BigDecimal totalAmount;

    @OneToMany(mappedBy = "order" , fetch = FetchType.LAZY , cascade = CascadeType.ALL , orphanRemoval = true)
    private List<OrderItemEntity> items = new ArrayList<>();

    public void addItem (OrderItemEntity item) {
        items.add(item);
        item.setOrder(this);
    }

    public void removeItem(OrderItemEntity item) {
        items.remove(item);
        item.setOrder(null);
    }

}
