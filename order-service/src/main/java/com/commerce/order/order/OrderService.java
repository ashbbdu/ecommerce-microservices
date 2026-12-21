package com.commerce.order.order;

import com.commerce.order.order.dto.request.CreateOrderRequest;
import com.commerce.order.order.dto.response.OrderResponse;

public interface OrderService {
    OrderResponse createOrder (CreateOrderRequest request);
}
