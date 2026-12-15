package com.commerce.catalog.product;

import com.commerce.catalog.category.CategoryEntity;
import com.commerce.catalog.category.CategoryRepository;
import com.commerce.catalog.common.dto.response.PageResponse;
import com.commerce.catalog.common.exception.ResourceAlreadyExistsException;
import com.commerce.catalog.common.exception.ResourceNotFoundException;
import com.commerce.catalog.product.dto.request.CreateProductRequest;
import com.commerce.catalog.product.dto.request.ProductFilterRequest;
import com.commerce.catalog.product.dto.response.ProductResponse;
import lombok.RequiredArgsConstructor;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;
import org.springframework.data.jpa.domain.Specification;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.math.BigDecimal;
import java.util.List;

@Service
@RequiredArgsConstructor
public class ProductServiceImpl implements ProductService{

    private final ProductRepository productRepository;
    private final ProductMapper productMapper;
    private final CategoryRepository categoryRepository;

    @Override
    @Transactional
    public ProductResponse create(CreateProductRequest request) {
        if(productRepository.existsByName(request.name())) {
            throw new ResourceAlreadyExistsException("Product with name : " + request.name() + " already present");
        }

        CategoryEntity category = categoryRepository.findById(request.category()).orElseThrow(() ->
                new ResourceNotFoundException("Category with id "+ request.category() + " not found !"));

        ProductEntity product = productRepository.save(productMapper.toEntity(request , category));
        return productMapper.toResponse(product);
    }

    @Override
    @Transactional(readOnly = true)
    public ProductResponse getById(Long productId) {
        ProductEntity product = productRepository.findById(productId).orElseThrow(() -> new ResourceNotFoundException("Product with id : " + productId + " not found"));
        return productMapper.toResponse(product);
    }

    @Override
    @Transactional(readOnly = true)
    public PageResponse<ProductResponse> getProducts(String categoryName , BigDecimal minPrice ,BigDecimal maxPrice , String q , Pageable pageable) {

//        Here we can use ProductFilterRequest instead of using three String categoryName , BigDecimal minPrice ,BigDecimal maxPrice
        Specification<ProductEntity> filter = Specification
                .where(ProductSpecifications.hasCategory(categoryName))
                .and(ProductSpecifications.priceAtLeast(minPrice))
                .and(ProductSpecifications.priceAtMost(maxPrice))
                .and(ProductSpecifications.nameContains(q));


        Page<ProductEntity> products = productRepository.findAll(filter , pageable);

        List<ProductResponse> content = products.getContent().stream().map(productMapper::toResponse).toList();



        return new PageResponse<>(
                content,
                products.getNumber(),
                products.getSize(),
                products.getTotalElements(),
                products.getTotalPages(),
                products.hasNext(),
                products.hasPrevious()
        );


//        public PageResponse<ProductResponse> list(Pageable pageable) {
//            Page<ProductEntity> page = productRepository.findAll(pageable);
//            Page<ProductResponse> mapped = page.map(productMapper::toResponse);
//            return PageResponse.from(mapped);
//        }



    }

    @Override
    @Transactional(readOnly = true)
    public PageResponse<ProductResponse> findByPriceRange(BigDecimal min, BigDecimal max, Pageable pageable) {
        Page<ProductEntity> products = productRepository.findByPriceRange(min , max , pageable);
        List<ProductResponse> content = products.getContent().stream().map(productMapper::toResponse).toList();
        return new PageResponse<>(
                    content,
                products.getNumber(),
                products.getSize(),
                products.getTotalElements(),
                products.getTotalPages(),
                products.hasNext(),
                products.hasPrevious()
        );
    }

    @Override
    @Transactional(readOnly = true)
    public PageResponse<ProductResponse> findByCategoryName(String categoryName , Pageable pageable) {
        Page<ProductEntity> products = productRepository.findByCategoryName(categoryName , pageable);
        List<ProductResponse> content = products.getContent().stream().map(productMapper::toResponse).toList();
        return new PageResponse<>(
                content,
                products.getNumber(),
                products.getSize(),
                products.getTotalElements(),
                products.getTotalPages(),
                products.hasNext(),
                products.hasPrevious()
        );
    }

    @Override
    @Transactional(readOnly = true)
    public PageResponse<ProductResponse> searchByNameLike(String q, Pageable pageable) {
        Page<ProductEntity> products = productRepository.searchByNameLike(q , pageable);
        List<ProductResponse> content = products.getContent().stream().map(productMapper::toResponse).toList();
        return new PageResponse<>(
                content,
                products.getNumber(),
                products.getSize(),
                products.getTotalElements(),
                products.getTotalPages(),
                products.hasNext(),
                products.hasPrevious()
        );
    }
}
