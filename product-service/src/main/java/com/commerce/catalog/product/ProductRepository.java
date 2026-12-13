package com.commerce.catalog.product;

import jakarta.validation.constraints.Min;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.JpaSpecificationExecutor;
import org.springframework.data.jpa.repository.Modifying;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

import java.math.BigDecimal;

public interface ProductRepository extends JpaRepository<ProductEntity , Long> , JpaSpecificationExecutor<ProductEntity> {
    public boolean existsByName (String name);

    @Query("SELECT p FROM ProductEntity p WHERE p.price BETWEEN :min AND :max")
    public Page<ProductEntity> findByPriceRange (
            @Param("min")BigDecimal min,
            @Param("max")BigDecimal max,
            Pageable pageable);

@Query("SELECT p FROM ProductEntity p WHERE p.category.name = :categoryName")
    public Page<ProductEntity> findByCategoryName(
            @Param("categoryName") String categoryName,
            Pageable pageable
    );

@Query(
        value = "SELECT * FROM products  WHERE LOWER(name) LIKE LOWER(CONCAT('%', :q, '%'))",
        countQuery = "SELECT Count(*) FROM products  WHERE LOWER(name) LIKE LOWER(CONCAT('%', :q, '%'))",
        nativeQuery = true
)
//or this JPQL
//@Query("SELECT p FROM ProductEntity p WHERE LOWER(p.name) LIKE LOWER(CONCAT('%', :q, '%'))")
Page<ProductEntity> searchByNameLike(@Param("q") String q, Pageable pageable);


@Modifying
@Query("UPDATE ProductEntity p SET p.price = p.price * :factor WHERE p.category.id = :categoryId")
int bulkUpdatePriceByCategory(@Param("categoryId") Long categoryId, @Param("factor") BigDecimal factor);

}
