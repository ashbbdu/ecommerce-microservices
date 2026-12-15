package com.commerce.catalog.product;

import jakarta.validation.constraints.Min;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;
import org.springframework.data.jpa.domain.Specification;
import org.springframework.data.jpa.repository.*;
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



//DTO Projection
//      Create record:
//  public record ProductListItem(
//      Long id,
//      String name,
//      BigDecimal price,
//      String categoryName
//  ) {}
//

//@Query("""
//      SELECT new com.commerce.catalog.product.dto.response.ProductListItem(
//          p.id, p.name, p.price, c.name
//      )
//      FROM ProductEntity p JOIN p.category c
//  """)
//Page<ProductListItem> findAllAsListItem(Pageable pageable);


//    Perfect — N+1 reproduced. 10 queries = 1 products + 8 unique categories + 1 count. Classic N+1 with first-level cache dedup.

//    we wrote this to avoid N+1
    @Override
    @EntityGraph(attributePaths = {"category"})
    Page<ProductEntity> findAll(Specification<ProductEntity> specs , Pageable pageable);


//      For custom @Query methods:     to avoid N+1
//  @Query("""
//      SELECT p FROM ProductEntity p
//      JOIN FETCH p.category
//      WHERE p.price BETWEEN :min AND :max
//  """)
//  Page<ProductEntity> findByPriceRangeEager(BigDecimal min, BigDecimal max, Pageable pageable);

}
