package com.commerce.order.order;

import com.commerce.order.order.dto.request.CreateOrderRequest;
import com.commerce.order.order.dto.response.OrderResponse;
import jakarta.validation.Valid;
import lombok.RequiredArgsConstructor;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;
import org.springframework.web.servlet.support.ServletUriComponentsBuilder;

import java.net.URI;

@RestController
@RequiredArgsConstructor
@RequestMapping("/api/v1/orders")
public class OrderController {
    private final OrderService orderService;

    @PostMapping
    public ResponseEntity<OrderResponse> createOrder (@RequestBody @Valid CreateOrderRequest request) {
        OrderResponse response = orderService.createOrder(request);

        System.out.println(response.id() + " order id");

        URI location = ServletUriComponentsBuilder
                .fromCurrentContextPath()
                .path("/api/v1/orders/{id}")
                .buildAndExpand(response.id())
                .toUri();

        return ResponseEntity.created(location).body(response);
//        return ResponseEntity.status(HttpStatus.CREATED).body(response);
    }
}
