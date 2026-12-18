package com.stockpilot.service;

import com.stockpilot.dto.Dtos.BillResponse;
import com.stockpilot.dto.Dtos.DashboardResponse;
import com.stockpilot.dto.Dtos.DaySales;
import com.stockpilot.dto.Dtos.ProductResponse;
import com.stockpilot.dto.Dtos.TopProduct;
import com.stockpilot.dto.Dtos.ReportResponse;
import com.stockpilot.model.Product;
import com.stockpilot.model.Sale;
import com.stockpilot.model.SaleItem;
import com.stockpilot.repository.ProductRepository;
import com.stockpilot.repository.SaleRepository;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.math.BigDecimal;
import java.time.LocalDate;
import java.time.LocalDateTime;
import java.util.List;

/** Dashboard numbers and the Owner-only sales/profit report. */
@Service
public class ReportService {

    private final ProductRepository products;
    private final SaleRepository sales;

    public ReportService(ProductRepository products, SaleRepository sales) {
        this.products = products;
        this.sales = sales;
    }

    @Transactional(readOnly = true)
    public DashboardResponse dashboard(boolean owner) {
        LocalDate today = LocalDate.now();
        BigDecimal todaySales = sales.totalSalesBetween(today.atStartOfDay(), today.plusDays(1).atStartOfDay());
        LocalDate monthStart = today.withDayOfMonth(1);
        BigDecimal monthSales = sales.totalSalesBetween(
                monthStart.atStartOfDay(), monthStart.plusMonths(1).atStartOfDay());

        List<Product> lowStock = products.findLowStock();
        long outOfStock = lowStock.stream().filter(p -> p.getStockQuantity() == 0).count();
        List<BillResponse> lastBills = sales.findTop5ByOrderBySaleDateDesc().stream()
                .map(BillResponse::of).toList();

        // Last 7 days sales for the dashboard chart (oldest -> today).
        java.util.List<DaySales> last7Days = new java.util.ArrayList<>();
        java.time.format.DateTimeFormatter dayName =
                java.time.format.DateTimeFormatter.ofPattern("EEE");
        for (int i = 6; i >= 0; i--) {
            LocalDate day = today.minusDays(i);
            BigDecimal amount = sales.totalSalesBetween(
                    day.atStartOfDay(), day.plusDays(1).atStartOfDay());
            last7Days.add(new DaySales(day.format(dayName), amount));
        }

        // Top 5 products by quantity sold (all time).
        java.util.Map<String, long[]> qtyByProduct = new java.util.HashMap<>();
        java.util.Map<String, BigDecimal> revenueByProduct = new java.util.HashMap<>();
        for (Sale sale : sales.findAll()) {
            for (SaleItem item : sale.getItems()) {
                String name = item.getProduct().getName();
                qtyByProduct.computeIfAbsent(name, k -> new long[1])[0] += item.getQuantity();
                revenueByProduct.merge(name, item.lineTotal(), BigDecimal::add);
            }
        }
        List<TopProduct> topProducts = qtyByProduct.entrySet().stream()
                .map(e -> new TopProduct(e.getKey(), e.getValue()[0], revenueByProduct.get(e.getKey())))
                .sorted((a, b) -> Long.compare(b.quantitySold(), a.quantitySold()))
                .limit(5)
                .toList();

        return new DashboardResponse(todaySales, monthSales, products.count(),
                lowStock.size(), outOfStock, sales.totalDue(),
                lowStock.stream().map(p -> ProductResponse.of(p, owner)).toList(),
                lastBills, last7Days, topProducts);
    }

    @Transactional(readOnly = true)
    public ReportResponse salesReport(LocalDate from, LocalDate to) {
        if (from == null) from = LocalDate.now().withDayOfMonth(1);
        if (to == null) to = LocalDate.now();
        if (to.isBefore(from)) throw new ApiException("To date cannot be before From date");

        LocalDateTime start = from.atStartOfDay();
        LocalDateTime end = to.plusDays(1).atStartOfDay();
        List<Sale> bills = sales.findBySaleDateBetweenOrderBySaleDateDesc(start, end.minusNanos(1));

        BigDecimal total = BigDecimal.ZERO, cash = BigDecimal.ZERO, upi = BigDecimal.ZERO;
        BigDecimal udhaar = BigDecimal.ZERO, partial = BigDecimal.ZERO, due = BigDecimal.ZERO;
        BigDecimal profit = BigDecimal.ZERO;

        for (Sale bill : bills) {
            total = total.add(bill.getTotalAmount());
            due = due.add(bill.getDueAmount());
            switch (bill.getPaymentType()) {
                case CASH -> cash = cash.add(bill.getTotalAmount());
                case UPI -> upi = upi.add(bill.getTotalAmount());
                case UDHAAR -> udhaar = udhaar.add(bill.getTotalAmount());
                case PARTIAL -> partial = partial.add(bill.getTotalAmount());
            }
            // Profit = (selling price - cost price) x quantity, using bill-time prices.
            for (SaleItem item : bill.getItems()) {
                BigDecimal margin = item.getUnitPrice().subtract(item.getCostPrice());
                profit = profit.add(margin.multiply(BigDecimal.valueOf(item.getQuantity())));
            }
        }
        return new ReportResponse(from, to, bills.size(), total, cash, upi, udhaar,
                partial, due, profit, bills.stream().map(BillResponse::of).toList());
    }
}
