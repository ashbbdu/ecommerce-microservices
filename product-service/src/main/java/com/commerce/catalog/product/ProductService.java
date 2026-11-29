package com.commerce.catalog.product;

import com.commerce.catalog.product.dto.request.CreateProductRequest;
import com.commerce.catalog.product.dto.response.ProductResponse;

public interface ProductService {
    ProductResponse create (CreateProductRequest request);
    ProductResponse getById (Long productId);
}
