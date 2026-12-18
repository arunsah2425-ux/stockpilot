package com.stockpilot.model;

import jakarta.persistence.*;
import java.math.BigDecimal;

/**
 * Table: sale_items — products inside one bill.
 * unitPrice/costPrice are copied at bill time, so if the product price
 * changes later, old bills and old profit do not change.
 */
@Entity
@Table(name = "sale_items")
public class SaleItem {

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;

    @ManyToOne(optional = false)
    @JoinColumn(name = "sale_id")
    private Sale sale;

    @ManyToOne(optional = false)
    @JoinColumn(name = "product_id")
    private Product product;

    @Column(nullable = false)
    private int quantity;

    @Column(nullable = false, precision = 12, scale = 2)
    private BigDecimal unitPrice; // selling price at bill time

    @Column(nullable = false, precision = 12, scale = 2)
    private BigDecimal costPrice; // cost price at bill time (for profit)

    public SaleItem() { }

    public SaleItem(Sale sale, Product product, int quantity) {
        this.sale = sale;
        this.product = product;
        this.quantity = quantity;
        this.unitPrice = product.getSellingPrice();
        this.costPrice = product.getCostPrice();
    }

    public BigDecimal lineTotal() {
        return unitPrice.multiply(BigDecimal.valueOf(quantity));
    }

    public Long getId() { return id; }
    public Sale getSale() { return sale; }
    public Product getProduct() { return product; }
    public int getQuantity() { return quantity; }
    public BigDecimal getUnitPrice() { return unitPrice; }
    public BigDecimal getCostPrice() { return costPrice; }
}
