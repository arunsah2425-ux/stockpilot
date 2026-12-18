package com.stockpilot.dto;

import com.stockpilot.model.*;
import jakarta.validation.constraints.*;

import java.math.BigDecimal;
import java.time.LocalDate;
import java.time.LocalDateTime;
import java.util.List;

/**
 * DTO = Data Transfer Object: the exact JSON shape sent to/from the browser.
 * Entities are never sent directly, so fields like the password hash or
 * (for Staff) the cost price cannot leak by accident.
 */
public final class Dtos {
    private Dtos() { }

    public record MeResponse(String name, String email, String role, String photoUrl) {
        public static MeResponse of(AppUser u) {
            return new MeResponse(u.getName(), u.getEmail(), u.getRole().name(), u.getPhotoUrl());
        }
    }

    // ---------- Staff accounts (Owner creates them; no public register) ----------
    public record StaffRequest(
            @NotBlank(message = "Staff name is required") String name,
            @NotBlank(message = "Email is required")
            @Email(message = "Enter a valid email address") String email,
            @NotBlank(message = "Password is required")
            @Size(min = 6, message = "Password must be at least 6 characters") String password) { }

    /** Never carries the password or its hash. */
    public record UserResponse(Long id, String name, String email, String role, String photoUrl) {
        public static UserResponse of(AppUser u) {
            return new UserResponse(u.getId(), u.getName(), u.getEmail(), u.getRole().name(),
                    u.getPhotoUrl());
        }
    }

    // ---------- Products ----------
    public record ProductRequest(
            String sku,
            @NotBlank(message = "Product name is required") String name,
            String category,
            @NotNull @DecimalMin(value = "0.0", message = "Cost price cannot be negative") BigDecimal costPrice,
            @NotNull @DecimalMin(value = "0.01", message = "Selling price must be more than 0") BigDecimal sellingPrice,
            @Min(value = 0, message = "Stock cannot be negative") int stockQuantity,
            @Min(value = 0, message = "Low-stock limit cannot be negative") int lowStockLimit,
            @Size(max = 1000, message = "Photo URL is too long") String imageUrl) { }

    /** costPrice is null for Staff login — profit data is Owner-only. */
    public record ProductResponse(Long id, String sku, String name, String category,
                                  BigDecimal costPrice, BigDecimal sellingPrice,
                                  int stockQuantity, int lowStockLimit, boolean lowStock,
                                  String imageUrl) {
        public static ProductResponse of(Product p, boolean includeCost) {
            return new ProductResponse(p.getId(), p.getSku(), p.getName(), p.getCategory(),
                    includeCost ? p.getCostPrice() : null, p.getSellingPrice(),
                    p.getStockQuantity(), p.getLowStockLimit(), p.isLowStock(),
                    p.getImageUrl());
        }
    }

    // ---------- Customers ----------
    public record CustomerRequest(
            @NotBlank(message = "Customer name is required") String name,
            String phone, String address) { }

    public record CustomerResponse(Long id, String name, String phone, String address,
                                   BigDecimal totalDue) {
        public static CustomerResponse of(Customer c, BigDecimal totalDue) {
            return new CustomerResponse(c.getId(), c.getName(), c.getPhone(), c.getAddress(), totalDue);
        }
    }

    // ---------- Billing ----------
    public record BillItemRequest(
            @NotNull Long productId,
            @Min(value = 1, message = "Quantity must be at least 1") int quantity) { }

    public record BillRequest(
            Long customerId,                       // null = walk-in customer
            @NotEmpty(message = "Add at least one product to the bill") List<BillItemRequest> items,
            @NotNull Sale.PaymentType paymentType, // CASH / UPI / UDHAAR / PARTIAL
            BigDecimal paidAmount) { }             // only needed for PARTIAL

    public record BillItemResponse(String productName, int quantity,
                                   BigDecimal unitPrice, BigDecimal lineTotal) { }

    public record BillResponse(Long id, String billNumber, String customerName,
                               LocalDateTime saleDate, BigDecimal totalAmount,
                               BigDecimal paidAmount, BigDecimal dueAmount,
                               String paymentType, List<BillItemResponse> items) {
        public static BillResponse of(Sale s) {
            List<BillItemResponse> items = s.getItems().stream()
                    .map(i -> new BillItemResponse(i.getProduct().getName(), i.getQuantity(),
                            i.getUnitPrice(), i.lineTotal()))
                    .toList();
            return new BillResponse(s.getId(), s.getBillNumber(),
                    s.getCustomer() == null ? "Walk-in Customer" : s.getCustomer().getName(),
                    s.getSaleDate(), s.getTotalAmount(), s.getPaidAmount(), s.getDueAmount(),
                    s.getPaymentType().name(), items);
        }
    }

    // ---------- Credit / Udhaar ----------
    public record PaymentRequest(
            @NotNull Long customerId,
            @NotNull @DecimalMin(value = "0.01", message = "Payment amount must be more than 0") BigDecimal amount,
            LocalDate paymentDate,
            String note) { }

    public record PaymentResponse(Long id, String billNumber, BigDecimal amount,
                                  LocalDate paymentDate, String note) {
        public static PaymentResponse of(Payment p) {
            return new PaymentResponse(p.getId(),
                    p.getSale() == null ? "-" : p.getSale().getBillNumber(),
                    p.getAmount(), p.getPaymentDate(), p.getNote());
        }
    }

    public record CreditCustomerResponse(Long customerId, String name, String phone,
                                         BigDecimal totalDue) { }

    // ---------- Dashboard & Report ----------
    public record DaySales(String label, BigDecimal amount) { }

    public record TopProduct(String name, long quantitySold, BigDecimal revenue) { }

    public record DashboardResponse(BigDecimal todaySales, BigDecimal monthSales,
                                    long totalProducts, long lowStockCount, long outOfStockCount,
                                    BigDecimal totalDue,
                                    List<ProductResponse> lowStockProducts,
                                    List<BillResponse> lastBills,
                                    List<DaySales> salesLast7Days,
                                    List<TopProduct> topProducts) { }

    public record ReportResponse(LocalDate from, LocalDate to, int billCount,
                                 BigDecimal totalSales, BigDecimal cashTotal,
                                 BigDecimal upiTotal, BigDecimal udhaarTotal,
                                 BigDecimal partialTotal, BigDecimal totalDue,
                                 BigDecimal profit, List<BillResponse> bills) { }
}
