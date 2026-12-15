package com.commerce.catalog.product;

import com.commerce.catalog.common.dto.response.PageResponse;
import com.commerce.catalog.product.dto.request.CreateProductRequest;
import com.commerce.catalog.product.dto.request.ProductFilterRequest;
import com.commerce.catalog.product.dto.response.ProductResponse;
import org.springframework.data.domain.Pageable;

import java.math.BigDecimal;
import java.util.List;

public interface ProductService {
    ProductResponse create (CreateProductRequest request);
    ProductResponse getById (Long productId);
    PageResponse<ProductResponse> getProducts (String categoryName , BigDecimal minPrice ,BigDecimal maxPrice , String q , Pageable pageable);
    PageResponse<ProductResponse> findByPriceRange (BigDecimal min , BigDecimal max , Pageable pageable);
    PageResponse<ProductResponse> findByCategoryName (String categoryName , Pageable pageable);
    PageResponse<ProductResponse> searchByNameLike (String q , Pageable pageable);

}
