package com.stockpilot.repository;

import com.stockpilot.model.*;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

import java.math.BigDecimal;
import java.time.LocalDateTime;
import java.util.List;
import java.util.Optional;

public interface ProductRepository extends JpaRepository<Product, Long> {
    List<Product> findByNameContainingIgnoreCaseOrCategoryContainingIgnoreCaseOrSkuContainingIgnoreCaseOrderByNameAsc(
            String name, String category, String sku);

    List<Product> findAllByOrderByNameAsc();

    /** Low stock = stockQuantity <= lowStockLimit (column-to-column compare needs JPQL). */
    @Query("SELECT p FROM Product p WHERE p.stockQuantity <= p.lowStockLimit ORDER BY p.stockQuantity ASC")
    List<Product> findLowStock();
}
