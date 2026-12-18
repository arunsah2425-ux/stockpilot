package com.stockpilot.model;

import jakarta.persistence.*;
import java.math.BigDecimal;

/** Table: products — one row per item the shop sells. */
@Entity
@Table(name = "products")
public class Product {

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;

    /** Short product code shown in inventory, e.g. SP-1001. */
    @Column(unique = true)
    private String sku;

    @Column(nullable = false)
    private String name;

    private String category;

    /** Price the shop paid (used for profit). Only the Owner sees this. */
    @Column(nullable = false, precision = 12, scale = 2)
    private BigDecimal costPrice;

    /** Price the customer pays. */
    @Column(nullable = false, precision = 12, scale = 2)
    private BigDecimal sellingPrice;

    @Column(nullable = false)
    private int stockQuantity;

    /** When stock falls to/below this number, the product shows a low-stock alert. */
    @Column(nullable = false)
    private int lowStockLimit;

    /** Optional photo link (image URL). Null/blank = show letter placeholder. */
    @Column(length = 1000)
    private String imageUrl;

    public Product() { }

    public Product(String sku, String name, String category, BigDecimal costPrice,
                   BigDecimal sellingPrice, int stockQuantity, int lowStockLimit) {
        this.sku = sku;
        this.name = name;
        this.category = category;
        this.costPrice = costPrice;
        this.sellingPrice = sellingPrice;
        this.stockQuantity = stockQuantity;
        this.lowStockLimit = lowStockLimit;
    }

    public boolean isLowStock() {
        return stockQuantity <= lowStockLimit;
    }

    public Long getId() { return id; }
    public String getSku() { return sku; }
    public void setSku(String sku) { this.sku = sku; }
    public String getName() { return name; }
    public void setName(String name) { this.name = name; }
    public String getCategory() { return category; }
    public void setCategory(String category) { this.category = category; }
    public BigDecimal getCostPrice() { return costPrice; }
    public void setCostPrice(BigDecimal costPrice) { this.costPrice = costPrice; }
    public BigDecimal getSellingPrice() { return sellingPrice; }
    public void setSellingPrice(BigDecimal sellingPrice) { this.sellingPrice = sellingPrice; }
    public int getStockQuantity() { return stockQuantity; }
    public void setStockQuantity(int stockQuantity) { this.stockQuantity = stockQuantity; }
    public int getLowStockLimit() { return lowStockLimit; }
    public void setLowStockLimit(int lowStockLimit) { this.lowStockLimit = lowStockLimit; }
    public String getImageUrl() { return imageUrl; }
    public void setImageUrl(String imageUrl) { this.imageUrl = imageUrl; }
}
