package com.commerce.catalog.product;

import com.commerce.catalog.product.dto.request.CreateProductRequest;
import com.commerce.catalog.product.dto.response.ProductResponse;
import jakarta.validation.Valid;
import jakarta.validation.constraints.Positive;
import lombok.RequiredArgsConstructor;
import org.springframework.http.ResponseEntity;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.security.core.Authentication;
import org.springframework.security.core.context.SecurityContextHolder;
import org.springframework.validation.annotation.Validated;
import org.springframework.web.bind.annotation.*;
import org.springframework.web.servlet.support.ServletUriComponentsBuilder;

import java.net.URI;
import java.util.Map;

@RestController
@RequestMapping("/api/v1/products")
@RequiredArgsConstructor
@Validated // to support path params etc
public class ProductController {
    private final ProductService productService;

    @GetMapping("/me-check")
    @PreAuthorize("hasAnyRole('ADMIN' , 'USER')")
    public ResponseEntity<Map<String , String>> meCheck () {
        Authentication authentication = SecurityContextHolder.getContext().getAuthentication();
        return ResponseEntity.ok(Map.of("subject" , authentication.getName() , "role" , authentication.getAuthorities().iterator().next().getAuthority()));

    }

    @PostMapping
    @PreAuthorize("hasRole('ADMIN')")
    public ResponseEntity<ProductResponse> create (@Valid @RequestBody CreateProductRequest request) {
        ProductResponse response = productService.create(request);
        URI location = ServletUriComponentsBuilder
                .fromCurrentRequest()
                .path("/{id}")
                .buildAndExpand(response.id())
                .toUri();

        return ResponseEntity.created(location).body(response);
    }

    @GetMapping(path = "/{productId}")
    @PreAuthorize("hasAnyRole('USER' , 'ADMIN')")
    public ResponseEntity<ProductResponse> getById (@PathVariable @Positive Long productId) {
        ProductResponse response = productService.getById(productId);

        return ResponseEntity.ok(response);
    }
}
