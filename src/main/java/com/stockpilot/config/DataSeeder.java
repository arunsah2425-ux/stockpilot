package com.stockpilot.config;

import com.stockpilot.dto.Dtos.BillItemRequest;
import com.stockpilot.dto.Dtos.BillRequest;
import com.stockpilot.model.AppUser;
import com.stockpilot.model.Customer;
import com.stockpilot.model.Product;
import com.stockpilot.model.Sale;
import com.stockpilot.repository.CustomerRepository;
import com.stockpilot.repository.ProductRepository;
import com.stockpilot.repository.SaleRepository;
import com.stockpilot.repository.UserRepository;
import com.stockpilot.service.BillingService;
import org.springframework.boot.CommandLineRunner;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.stereotype.Component;

import java.math.BigDecimal;
import java.time.LocalDateTime;
import java.util.List;

/**
 * Runs once on first startup (when the users table is empty) and creates
 * demo logins, Indian shop products, customers and sample bills spread
 * over the last few days, so the dashboard chart and cards look alive
 * immediately. On later runs it does nothing.
 */
@Component
public class DataSeeder implements CommandLineRunner {

    private final UserRepository users;
    private final ProductRepository products;
    private final CustomerRepository customers;
    private final SaleRepository sales;
    private final BillingService billing;
    private final PasswordEncoder encoder;

    public DataSeeder(UserRepository users, ProductRepository products, CustomerRepository customers,
                      SaleRepository sales, BillingService billing, PasswordEncoder encoder) {
        this.users = users;
        this.products = products;
        this.customers = customers;
        this.sales = sales;
        this.billing = billing;
        this.encoder = encoder;
    }

    @Override
    public void run(String... args) {
        if (users.count() > 0) return; // already seeded

        users.save(new AppUser("Shop Owner", "owner@stockpilot.local",
                encoder.encode("owner123"), AppUser.Role.OWNER));
        users.save(new AppUser("Shop Staff", "staff@stockpilot.local",
                encoder.encode("staff123"), AppUser.Role.STAFF));

        Product rice = save("GR-001", "Basmati Rice 5kg", "Grocery", "420", "499", 40, 10);
        Product atta = save("GR-002", "Atta 10kg", "Grocery", "380", "450", 25, 8);
        Product oil = save("GR-003", "Mustard Oil 1L", "Grocery", "150", "185", 8, 10);   // low stock
        Product sugar = save("GR-004", "Sugar 1kg", "Grocery", "38", "45", 80, 20);
        Product dal = save("GR-005", "Arhar Dal 1kg", "Grocery", "135", "165", 35, 10);
        Product tea = save("GR-006", "Tea Leaves 500g", "Grocery", "210", "260", 22, 8);
        Product biscuits = save("SN-001", "Glucose Biscuits Pack", "Snacks", "8", "10", 200, 50);
        Product namkeen = save("SN-002", "Aloo Bhujia 400g", "Snacks", "55", "75", 45, 15);
        Product soap = save("DU-001", "Bathing Soap", "Daily Use", "28", "40", 120, 30);
        Product shampoo = save("DU-002", "Shampoo 340ml", "Daily Use", "145", "199", 4, 10); // low stock
        save("DU-003", "Toothpaste 150g", "Daily Use", "75", "99", 0, 10);                    // out of stock
        Product notebook = save("ST-001", "Notebook A4", "Stationery", "45", "70", 60, 15);
        Product charger = save("EL-001", "Mobile Charger", "Electronics", "220", "349", 18, 5);
        Product bulb = save("EL-002", "LED Bulb 9W", "Electronics", "85", "130", 50, 12);

        Customer rahul = customers.save(new Customer("Rahul Kumar", "9876543210", "Main Road"));
        Customer priya = customers.save(new Customer("Priya Singh", "9123456780", "Station Road"));
        customers.save(new Customer("Amit Verma", "9988776655", "College Road"));
        customers.save(new Customer("Sunita Devi", "9012345678", "Temple Street"));

        // Sample bills over the last 6 days so the dashboard chart has shape.
        billDaysAgo(6, null, Sale.PaymentType.CASH, null,
                item(rice, 1), item(sugar, 2));
        billDaysAgo(5, priya, Sale.PaymentType.UPI, null,
                item(tea, 1), item(biscuits, 10), item(soap, 2));
        billDaysAgo(4, null, Sale.PaymentType.CASH, null,
                item(atta, 1), item(dal, 2), item(namkeen, 3));
        billDaysAgo(3, rahul, Sale.PaymentType.UDHAAR, null,
                item(oil, 2), item(sugar, 5));
        billDaysAgo(2, null, Sale.PaymentType.UPI, null,
                item(charger, 1), item(bulb, 2));
        billDaysAgo(1, priya, Sale.PaymentType.CASH, null,
                item(notebook, 4), item(biscuits, 5));
        // Today: walk-in cash bill + Rahul partial (udhaar due shows on dashboard).
        billing.createBill(new BillRequest(null,
                List.of(item(rice, 1), item(sugar, 2), item(soap, 3)),
                Sale.PaymentType.CASH, null));
        billing.createBill(new BillRequest(rahul.getId(),
                List.of(item(atta, 1), item(shampoo, 1), item(biscuits, 4)),
                Sale.PaymentType.PARTIAL, bd("400")));
    }

    private Product save(String sku, String name, String category, String cost,
                         String price, int stock, int lowLimit) {
        return products.save(new Product(sku, name, category, bd(cost), bd(price), stock, lowLimit));
    }

    private BillItemRequest item(Product product, int quantity) {
        return new BillItemRequest(product.getId(), quantity);
    }

    /** Creates a bill, then back-dates it for demo chart data. */
    private void billDaysAgo(int daysAgo, Customer customer, Sale.PaymentType type,
                             BigDecimal paid, BillItemRequest... items) {
        Sale sale = billing.createBill(new BillRequest(
                customer == null ? null : customer.getId(), List.of(items), type, paid));
        sale.setSaleDate(LocalDateTime.now().minusDays(daysAgo).withHour(11).withMinute(30));
        sales.save(sale);
    }

    private BigDecimal bd(String value) {
        return new BigDecimal(value);
    }
}
