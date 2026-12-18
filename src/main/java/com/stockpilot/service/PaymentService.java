package com.stockpilot.service;

import com.stockpilot.dto.Dtos.PaymentRequest;
import com.stockpilot.model.Customer;
import com.stockpilot.model.Payment;
import com.stockpilot.model.Sale;
import com.stockpilot.repository.CustomerRepository;
import com.stockpilot.repository.PaymentRepository;
import com.stockpilot.repository.SaleRepository;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.math.BigDecimal;
import java.time.LocalDate;
import java.util.ArrayList;
import java.util.List;

/**
 * Udhaar payment logic.
 * A payment clears the customer's OLDEST due bill first (FIFO),
 * then the next bill, until the paid amount is used up.
 * Each bill-wise part is saved as a row in the payments table,
 * so the payment history always shows which bill was cleared.
 */
@Service
public class PaymentService {

    private final CustomerRepository customers;
    private final SaleRepository sales;
    private final PaymentRepository payments;

    public PaymentService(CustomerRepository customers, SaleRepository sales, PaymentRepository payments) {
        this.customers = customers;
        this.sales = sales;
        this.payments = payments;
    }

    @Transactional
    public List<Payment> recordPayment(PaymentRequest request) {
        Customer customer = customers.findById(request.customerId())
                .orElseThrow(() -> new ApiException("Customer not found"));

        BigDecimal totalDue = sales.totalDueOfCustomer(customer.getId());
        if (totalDue.compareTo(BigDecimal.ZERO) <= 0) {
            throw new ApiException(customer.getName() + " has no pending credit due");
        }
        if (request.amount().compareTo(totalDue) > 0) {
            throw new ApiException("Payment is more than the pending credit due of Rs " + totalDue);
        }

        LocalDate date = request.paymentDate() == null ? LocalDate.now() : request.paymentDate();
        BigDecimal remaining = request.amount();
        List<Payment> created = new ArrayList<>();

        List<Sale> dueBills = sales.findByCustomerIdAndDueAmountGreaterThanOrderBySaleDateAsc(
                customer.getId(), BigDecimal.ZERO);

        for (Sale bill : dueBills) {
            if (remaining.compareTo(BigDecimal.ZERO) <= 0) break;
            // Pay this bill fully, or as much as is left of the payment.
            BigDecimal payForThisBill = remaining.min(bill.getDueAmount());
            bill.setDueAmount(bill.getDueAmount().subtract(payForThisBill));
            bill.setPaidAmount(bill.getPaidAmount().add(payForThisBill));
            sales.save(bill);
            created.add(payments.save(new Payment(customer, bill, payForThisBill, date, request.note())));
            remaining = remaining.subtract(payForThisBill);
        }
        return created;
    }
}
