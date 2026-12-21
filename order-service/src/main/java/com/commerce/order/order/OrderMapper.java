package com.commerce.order.order;

import com.commerce.order.order.dto.response.OrderItemResponse;
import com.commerce.order.order.dto.response.OrderResponse;
import org.springframework.stereotype.Component;

import java.util.List;

@Component
public class OrderMapper {
    public OrderResponse toResponse (OrderEntity entity , List<OrderItemEntity> orderItemEntity) {
        return new OrderResponse(
                entity.getId(),
                entity.getUserEmail(),
                entity.getStatus(),
                entity.getTotalAmount(),
                toOrderItemResponse(orderItemEntity),
                entity.getCreatedAt(),
                entity.getUpdatedAt()

        );
    }

    public List<OrderItemResponse> toOrderItemResponse(List<OrderItemEntity> entities) {

        return entities.stream()
                .map(res -> new OrderItemResponse(
                        res.getId(),
                        res.getProductId(),
                        res.getProductName(),
                        res.getQuantity(),
                        res.getUnitPrice(),
                        res.getSubTotal()
                ))
                .toList();
    }


}
