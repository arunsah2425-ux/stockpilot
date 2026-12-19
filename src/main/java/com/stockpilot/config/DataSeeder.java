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
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.boot.CommandLineRunner;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.stereotype.Component;

import javax.sql.DataSource;
import java.math.BigDecimal;
import java.sql.Connection;
import java.sql.ResultSet;
import java.sql.Statement;
import java.time.LocalDateTime;
import java.util.List;

/**
 * First startup (users table empty): creates the two Owner accounts, the
 * Staff demo login, Indian shop products, customers and sample bills.
 *
 * Later startups only run a safe, idempotent owner migration:
 *  - if the old default owner (owner@stockpilot.local) still exists and
 *    the new owner email does not, that row becomes the new owner;
 *  - the second owner is created only if missing.
 * Passwords changed later from the UI are never reset by this class.
 * Owner passwords are stored here only as BCrypt hashes, never plain text.
 */
@Component
public class DataSeeder implements CommandLineRunner {

    private static final Logger log = LoggerFactory.getLogger(DataSeeder.class);

    private final UserRepository users;
    private final ProductRepository products;
    private final CustomerRepository customers;
    private final SaleRepository sales;
    private final BillingService billing;
    private final PasswordEncoder encoder;
    private final DataSource dataSource;

    public DataSeeder(UserRepository users, ProductRepository products, CustomerRepository customers,
                      SaleRepository sales, BillingService billing, PasswordEncoder encoder,
                      DataSource dataSource) {
        this.users = users;
        this.products = products;
        this.customers = customers;
        this.sales = sales;
        this.billing = billing;
        this.encoder = encoder;
        this.dataSource = dataSource;
    }

    // Owner accounts chosen by the shop owner (BCrypt hashes only).
    static final String OWNER_EMAIL = "arun@gmail.com";
    static final String OWNER_PASSWORD_HASH = "$2a$10$9ksbtFUFTobX1mF4/YLrJewwN5Knb3cZCYoadoNuiyEepQAQWWM5O";
    static final String SECOND_OWNER_EMAIL = "maniraj@gmail.com";
    static final String SECOND_OWNER_PASSWORD_HASH = "$2a$10$v1thhMcw0rrHoR.SGIKLrOP5qxEvqVX5yVboG3aZLSoMPFfoe4u2C";
    private static final String OLD_OWNER_EMAIL = "owner@stockpilot.local";
    static final String DEMO_EMAIL = "demo@stockpilot.local";

    @Override
    public void run(String... args) {
        ensureRoleColumnAcceptsAllRoles();
        if (users.count() > 0) {
            migrateOwners();
            return; // demo data already seeded
        }

        users.save(new AppUser("Arun", OWNER_EMAIL,
                OWNER_PASSWORD_HASH, AppUser.Role.OWNER));
        users.save(new AppUser("Maniraj", SECOND_OWNER_EMAIL,
                SECOND_OWNER_PASSWORD_HASH, AppUser.Role.OWNER));
        users.save(new AppUser("Shop Staff", "staff@stockpilot.local",
                encoder.encode("staff123"), AppUser.Role.STAFF));
        users.save(new AppUser("Demo User", DEMO_EMAIL,
                encoder.encode("demo123"), AppUser.Role.DEMO));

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

    /**
     * Old databases were created when Role had only OWNER/STAFF, so MySQL
     * made users.role an ENUM('OWNER','STAFF'). Inserting the new DEMO role
     * then fails with "Data truncated for column 'role'" and the app cannot
     * start (502). Convert the column to VARCHAR once; harmless afterwards.
     * Never throws: a failure here must not stop the app from starting.
     */
    private void ensureRoleColumnAcceptsAllRoles() {
        try (Connection con = dataSource.getConnection();
             Statement st = con.createStatement()) {
            String db = con.getMetaData().getDatabaseProductName();
            if (db != null && (db.toLowerCase().contains("mysql")
                    || db.toLowerCase().contains("maria"))) {
                String type = null;
                try (ResultSet rs = st.executeQuery(
                        "SELECT DATA_TYPE FROM INFORMATION_SCHEMA.COLUMNS "
                        + "WHERE TABLE_SCHEMA = DATABASE() AND TABLE_NAME = 'users' "
                        + "AND COLUMN_NAME = 'role'")) {
                    if (rs.next()) type = rs.getString(1);
                }
                if ("enum".equalsIgnoreCase(type)) {
                    st.execute("ALTER TABLE users MODIFY role VARCHAR(20) NOT NULL");
                    log.info("users.role converted from ENUM to VARCHAR(20)");
                }
            } else {
                // H2 (dev/test): same conversion, H2 syntax. Fresh tables are
                // already varchar, so this is a no-op safeguard.
                try {
                    st.execute("ALTER TABLE users ALTER COLUMN role VARCHAR(20)");
                } catch (Exception ignored) {
                    // column already fine
                }
            }
        } catch (Exception e) {
            log.warn("Could not check/alter users.role column: {}", e.getMessage());
        }
    }

    /** Idempotent: safe on every startup, never resets a changed password.
     *  Each step is guarded so a seeding problem can never crash the app. */
    private void migrateOwners() {
        try {
            if (users.findByEmail(OWNER_EMAIL).isEmpty()) {
                users.findByEmail(OLD_OWNER_EMAIL).ifPresent(oldOwner -> {
                    oldOwner.setName("Arun");
                    oldOwner.setEmail(OWNER_EMAIL);
                    oldOwner.setPassword(OWNER_PASSWORD_HASH);
                    users.save(oldOwner);
                });
            }
        } catch (Exception e) {
            log.warn("Owner migration skipped: {}", e.getMessage());
        }
        try {
            if (users.findByEmail(SECOND_OWNER_EMAIL).isEmpty()) {
                users.save(new AppUser("Maniraj", SECOND_OWNER_EMAIL,
                        SECOND_OWNER_PASSWORD_HASH, AppUser.Role.OWNER));
            }
        } catch (Exception e) {
            log.warn("Second owner seed skipped: {}", e.getMessage());
        }
        // Read-only demo account anyone may use to look around.
        try {
            if (users.findByEmail(DEMO_EMAIL).isEmpty()) {
                users.save(new AppUser("Demo User", DEMO_EMAIL,
                        encoder.encode("demo123"), AppUser.Role.DEMO));
            }
        } catch (Exception e) {
            log.warn("Demo account seed skipped: {}", e.getMessage());
        }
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
