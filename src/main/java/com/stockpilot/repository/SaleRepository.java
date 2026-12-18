package com.stockpilot.repository;

import com.stockpilot.model.*;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

import java.math.BigDecimal;
import java.time.LocalDateTime;
import java.util.List;
import java.util.Optional;

public interface SaleRepository extends JpaRepository<Sale, Long> {
    List<Sale> findTop5ByOrderBySaleDateDesc();

    List<Sale> findBySaleDateBetweenOrderBySaleDateDesc(LocalDateTime from, LocalDateTime to);

    /** Customer's total udhaar still pending. */
    @Query("SELECT COALESCE(SUM(s.dueAmount), 0) FROM Sale s WHERE s.customer.id = :customerId")
    BigDecimal totalDueOfCustomer(@Param("customerId") Long customerId);

    /** Whole shop's pending udhaar (dashboard card). */
    @Query("SELECT COALESCE(SUM(s.dueAmount), 0) FROM Sale s")
    BigDecimal totalDue();

    /** Oldest due bills first - payments clear these before newer bills (FIFO). */
    List<Sale> findByCustomerIdAndDueAmountGreaterThanOrderBySaleDateAsc(Long customerId, BigDecimal zero);

    @Query("SELECT COALESCE(SUM(s.totalAmount), 0) FROM Sale s WHERE s.saleDate BETWEEN :from AND :to")
    BigDecimal totalSalesBetween(@Param("from") LocalDateTime from, @Param("to") LocalDateTime to);
}
