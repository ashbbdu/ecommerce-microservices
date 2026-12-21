package com.commerce.order.order;

import com.commerce.order.order.dto.request.CreateOrderRequest;
import com.commerce.order.order.dto.response.OrderResponse;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.math.BigDecimal;
import java.util.List;

@Service
@RequiredArgsConstructor
public class OrderServiceImpl implements OrderService {
    private final OrderRepository orderRepository;
    private final OrderMapper orderMapper;
    @Override
    @Transactional
    public OrderResponse createOrder(CreateOrderRequest request) {
        OrderEntity order = new OrderEntity();

        order.setUserEmail(request.userEmail());
//        order.setTotalAmount(BigDecimal.valueOf(10.00));

        BigDecimal totalAmount = null;
       List<OrderItemEntity> items = request.items().stream().map(res -> {
            OrderItemEntity orderItems = new OrderItemEntity();
            orderItems.setProductId(res.productId());
            orderItems.setProductName(res.productName());
            orderItems.setQuantity(res.quantity());
            orderItems.setUnitPrice(res.unitPrice());
           BigDecimal subTotal = res.unitPrice()
                   .multiply(BigDecimal.valueOf(res.quantity()));
            orderItems.setSubTotal(subTotal);
            order.addItem(orderItems);
            return orderItems;

        }).toList();


        BigDecimal totalOrderAmount = items.stream()
                .map(OrderItemEntity::getSubTotal)
                .reduce(BigDecimal.ZERO, BigDecimal::add);
        order.setTotalAmount(totalOrderAmount);
        order.setItems(items);

       OrderEntity savedOrder = orderRepository.save(order);


        return orderMapper.toResponse(savedOrder , items);
    }
}
