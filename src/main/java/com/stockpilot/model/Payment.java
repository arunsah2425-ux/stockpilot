package com.stockpilot.model;

import jakarta.persistence.*;
import java.math.BigDecimal;
import java.time.LocalDate;

/**
 * Table: payments — every udhaar instalment the customer pays later.
 * One payment entry from the Credit page can create rows against the
 * customer's oldest due bills first (FIFO), so history stays bill-wise.
 */
@Entity
@Table(name = "payments")
public class Payment {

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;

    @ManyToOne(optional = false)
    @JoinColumn(name = "customer_id")
    private Customer customer;

    @ManyToOne
    @JoinColumn(name = "sale_id")
    private Sale sale;

    @Column(nullable = false, precision = 12, scale = 2)
    private BigDecimal amount;

    @Column(nullable = false)
    private LocalDate paymentDate = LocalDate.now();

    private String note;

    public Payment() { }

    public Payment(Customer customer, Sale sale, BigDecimal amount, LocalDate paymentDate, String note) {
        this.customer = customer;
        this.sale = sale;
        this.amount = amount;
        this.paymentDate = paymentDate;
        this.note = note;
    }

    public Long getId() { return id; }
    public Customer getCustomer() { return customer; }
    public Sale getSale() { return sale; }
    public BigDecimal getAmount() { return amount; }
    public LocalDate getPaymentDate() { return paymentDate; }
    public String getNote() { return note; }
}
