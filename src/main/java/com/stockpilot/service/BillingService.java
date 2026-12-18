package com.stockpilot.service;

import com.stockpilot.dto.Dtos.BillItemRequest;
import com.stockpilot.dto.Dtos.BillRequest;
import com.stockpilot.model.*;
import com.stockpilot.repository.CustomerRepository;
import com.stockpilot.repository.ProductRepository;
import com.stockpilot.repository.SaleRepository;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.math.BigDecimal;
import java.util.LinkedHashMap;
import java.util.Map;

/**
 * Billing logic — the heart of StockPilot.
 *
 * @Transactional means: bill save + stock decrease + due record either
 * ALL happen together, or (on any error) NONE of them happen.
 * A half-saved bill is never left in the database.
 */
@Service
public class BillingService {

    private final ProductRepository products;
    private final CustomerRepository customers;
    private final SaleRepository sales;

    public BillingService(ProductRepository products, CustomerRepository customers, SaleRepository sales) {
        this.products = products;
        this.customers = customers;
        this.sales = sales;
    }

    @Transactional
    public Sale createBill(BillRequest request) {
        // 1) Customer is optional (walk-in), but udhaar needs a named customer.
        Customer customer = null;
        if (request.customerId() != null) {
            customer = customers.findById(request.customerId())
                    .orElseThrow(() -> new ApiException("Customer not found"));
        }
        boolean creditBill = request.paymentType() == Sale.PaymentType.UDHAAR
                || request.paymentType() == Sale.PaymentType.PARTIAL;
        if (creditBill && customer == null) {
            throw new ApiException("Select a customer for Credit/Partial payment");
        }

        // 2) Merge duplicate cart lines (same product added twice = one line).
        Map<Long, Integer> quantityByProduct = new LinkedHashMap<>();
        for (BillItemRequest item : request.items()) {
            quantityByProduct.merge(item.productId(), item.quantity(), Integer::sum);
        }

        // 3) Check stock for every product BEFORE changing anything.
        Sale sale = new Sale();
        sale.setCustomer(customer);
        sale.setPaymentType(request.paymentType());
        BigDecimal total = BigDecimal.ZERO;

        for (Map.Entry<Long, Integer> entry : quantityByProduct.entrySet()) {
            Product product = products.findById(entry.getKey())
                    .orElseThrow(() -> new ApiException("Product not found"));
            int quantity = entry.getValue();
            if (quantity > product.getStockQuantity()) {
                throw new ApiException("Only " + product.getStockQuantity()
                        + " left in stock for " + product.getName());
            }
            SaleItem saleItem = new SaleItem(sale, product, quantity);
            sale.getItems().add(saleItem);
            total = total.add(saleItem.lineTotal());
        }

        // 4) Paid / due calculation: due = total - paid.
        BigDecimal paid = switch (request.paymentType()) {
            case CASH, UPI -> total;                       // full payment now
            case UDHAAR -> BigDecimal.ZERO;                // nothing paid now
            case PARTIAL -> validatePartial(request.paidAmount(), total);
        };
        sale.setTotalAmount(total);
        sale.setPaidAmount(paid);
        sale.setDueAmount(total.subtract(paid));

        // 5) Decrease stock and save the bill (same transaction).
        for (SaleItem item : sale.getItems()) {
            Product product = item.getProduct();
            product.setStockQuantity(product.getStockQuantity() - item.getQuantity());
            products.save(product);
        }
        Sale saved = sales.save(sale);

        // 6) Bill number from the database id: first bill = SP-1001.
        saved.setBillNumber("SP-" + (1000 + saved.getId()));
        return sales.save(saved);
    }

    private BigDecimal validatePartial(BigDecimal paid, BigDecimal total) {
        if (paid == null || paid.compareTo(BigDecimal.ZERO) <= 0) {
            throw new ApiException("Enter how much the customer paid now");
        }
        if (paid.compareTo(total) >= 0) {
            throw new ApiException("Partial payment must be less than the bill total. Use Cash/UPI for full payment.");
        }
        return paid;
    }
}
