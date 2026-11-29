package com.commerce.catalog.product;

import com.commerce.catalog.common.exception.ResourceAlreadyExistsException;
import com.commerce.catalog.common.exception.ResourceNotFoundException;
import com.commerce.catalog.product.dto.request.CreateProductRequest;
import com.commerce.catalog.product.dto.response.ProductResponse;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

@Service
@RequiredArgsConstructor
public class ProductServiceImpl implements ProductService{

    private final ProductRepository productRepository;
    private final ProductMapper productMapper;

    @Override
    @Transactional
    public ProductResponse create(CreateProductRequest request) {
        if(productRepository.existsByName(request.name())) {
            throw new ResourceAlreadyExistsException("Product with name : " + request.name() + " already present");
        }

        ProductEntity product = productRepository.save(productMapper.toEntity(request));
        return productMapper.toResponse(product);
    }

    @Override
    @Transactional(readOnly = true)
    public ProductResponse getById(Long productId) {
        System.out.println(productId + " productIdash");
        ProductEntity product = productRepository.findById(productId).orElseThrow(() -> new ResourceNotFoundException("Product with id : " + productId + " not found"));
        return productMapper.toResponse(product);
    }
}
