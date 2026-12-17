package com.commerce.catalog.product;

import com.commerce.catalog.common.dto.response.PageResponse;
import com.commerce.catalog.product.dto.request.CreateProductRequest;
import com.commerce.catalog.product.dto.request.ProductFilterRequest;
import com.commerce.catalog.product.dto.response.ProductResponse;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.tags.Tag;
import jakarta.validation.Valid;
import jakarta.validation.constraints.Positive;
import lombok.RequiredArgsConstructor;
import org.springframework.data.domain.Pageable;
import org.springframework.data.domain.Sort;
import org.springframework.data.web.PageableDefault;
import org.springframework.http.ResponseEntity;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.security.core.Authentication;
import org.springframework.security.core.context.SecurityContextHolder;
import org.springframework.validation.annotation.Validated;
import org.springframework.web.bind.annotation.*;
import org.springframework.web.servlet.support.ServletUriComponentsBuilder;

import java.math.BigDecimal;
import java.net.URI;
import java.util.List;
import java.util.Map;

@RestController
@RequestMapping("/api/v1/products")
@RequiredArgsConstructor
@Validated // to support path params etc

@Tag(name = "Products" , description = "Products Catalog Endpoints")
public class ProductController {
    private final ProductService productService;

    @GetMapping("/me-check")
    @PreAuthorize("hasAnyRole('ADMIN' , 'USER')")
    @Operation(summary = "Check Permission on me")
    public ResponseEntity<Map<String , String>> meCheck () {
        Authentication authentication = SecurityContextHolder.getContext().getAuthentication();
        return ResponseEntity.ok(Map.of("subject" , authentication.getName() , "role" , authentication.getAuthorities().iterator().next().getAuthority()));

    }

    @PostMapping
    @PreAuthorize("hasRole('ADMIN')")
    @Operation(summary = "Create Products Request")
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
    @Operation(summary = "Get Product By Id")
    public ResponseEntity<ProductResponse> getById (@PathVariable @Positive Long productId) {
        ProductResponse response = productService.getById(productId);

        return ResponseEntity.ok(response);
    }

    @GetMapping
    @PreAuthorize("hasAnyRole('USER' , 'ADMIN')")
    @Operation(summary = "Get All Products")
    public ResponseEntity<PageResponse<ProductResponse>> getProducts (
            @RequestParam(required = false) String categoryName,
            @RequestParam(required = false) BigDecimal minPrice,
            @RequestParam(required = false) BigDecimal maxPrice,
            @RequestParam(required = false) String q,
            @PageableDefault(size = 10 , page = 0 , sort = {"createdAt" , "id"} , direction = Sort.Direction.ASC) Pageable pageable) {
        return ResponseEntity.ok(productService.getProducts(categoryName , minPrice , maxPrice , q , pageable));
    }

    @GetMapping("/price-range")
    @PreAuthorize("hasAnyRole('USER', 'ADMIN')")
    public ResponseEntity<PageResponse<ProductResponse>> findByPriceRange(
            @RequestParam BigDecimal min,
            @RequestParam BigDecimal max,
            Pageable pageable) {
        return ResponseEntity.ok(productService.findByPriceRange(min, max, pageable));
    }

    @GetMapping("/category-name")
    @PreAuthorize("hasAnyRole('USER', 'ADMIN')")
    public ResponseEntity<PageResponse<ProductResponse>> findByCategoryName(
            @RequestParam String categoryName,
            Pageable pageable) {
        return ResponseEntity.ok(productService.findByCategoryName(categoryName , pageable));
    }

    @GetMapping("/by-name")
    @PreAuthorize("hasAnyRole('USER', 'ADMIN')")
    public ResponseEntity<PageResponse<ProductResponse>> searchByNameLike(
            @RequestParam String q,
            Pageable pageable) {
        return ResponseEntity.ok(productService.searchByNameLike(q , pageable));
    }

}
