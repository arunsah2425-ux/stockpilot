package com.stockpilot.controller;

import com.stockpilot.dto.Dtos.*;
import com.stockpilot.model.AppUser;
import com.stockpilot.model.Customer;
import com.stockpilot.model.Product;
import com.stockpilot.model.Sale;
import com.stockpilot.repository.CustomerRepository;
import com.stockpilot.repository.PaymentRepository;
import com.stockpilot.repository.ProductRepository;
import com.stockpilot.repository.SaleRepository;
import com.stockpilot.repository.UserRepository;
import com.stockpilot.service.ApiException;
import com.stockpilot.service.BillingService;
import com.stockpilot.service.PaymentService;
import com.stockpilot.service.ReportService;
import jakarta.validation.Valid;
import org.springframework.format.annotation.DateTimeFormat;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.security.core.Authentication;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.web.bind.annotation.*;
import org.springframework.web.multipart.MultipartFile;

import java.math.BigDecimal;
import java.time.LocalDate;
import java.util.List;
import java.util.Map;
import java.util.UUID;

/**
 * REST API controllers. The HTML/JavaScript pages call these /api/... URLs.
 * CRUD = Create (POST), Read (GET), Update (PUT), Delete (DELETE).
 */
public final class ApiControllers {
    private ApiControllers() { }

    static boolean isOwner(Authentication auth) {
        return auth.getAuthorities().stream()
                .anyMatch(a -> a.getAuthority().equals("ROLE_OWNER"));
    }

    /** Validate an uploaded photo and return its file extension. */
    static String photoExtension(MultipartFile photo) {
        if (photo == null || photo.isEmpty()) {
            throw new ApiException("Please choose a photo first");
        }
        if (photo.getSize() > 5L * 1024 * 1024) {
            throw new ApiException("Photo is too big. Please choose a photo under 5 MB");
        }
        return switch (String.valueOf(photo.getContentType()).toLowerCase()) {
            case "image/jpeg" -> ".jpg";
            case "image/png" -> ".png";
            case "image/gif" -> ".gif";
            case "image/webp" -> ".webp";
            case "image/bmp" -> ".bmp";
            default -> throw new ApiException(
                    "Only photo files are allowed (JPG, PNG, GIF, WEBP or BMP)");
        };
    }

    /** Delete a previously uploaded file (best-effort cleanup). */
    static void deleteUploadedFile(String url, String urlPrefix, String dir) {
        if (url != null && url.startsWith(urlPrefix)) {
            try {
                java.nio.file.Files.deleteIfExists(java.nio.file.Paths.get(dir)
                        .resolve(java.nio.file.Paths.get(url).getFileName().toString()));
            } catch (java.io.IOException ignored) { /* old file cleanup is best-effort */ }
        }
    }

    /** Turns business errors into clean JSON: {"error": "Only 3 left in stock..."} */
    @RestControllerAdvice
    static class ErrorHandler {
        @ExceptionHandler(ApiException.class)
        ResponseEntity<Map<String, String>> handle(ApiException e) {
            return ResponseEntity.badRequest().body(Map.of("error", e.getMessage()));
        }

        @ExceptionHandler(org.springframework.web.multipart.MaxUploadSizeExceededException.class)
        ResponseEntity<Map<String, String>> handleTooBig(
                org.springframework.web.multipart.MaxUploadSizeExceededException e) {
            return ResponseEntity.badRequest().body(Map.of("error",
                    "Photo is too big. Please choose a photo under 5 MB"));
        }

        @ExceptionHandler(org.springframework.web.bind.MethodArgumentNotValidException.class)
        ResponseEntity<Map<String, String>> handleValidation(
                org.springframework.web.bind.MethodArgumentNotValidException e) {
            String message = e.getBindingResult().getFieldErrors().stream()
                    .findFirst().map(f -> f.getDefaultMessage()).orElse("Invalid input");
            return ResponseEntity.badRequest().body(Map.of("error", message));
        }
    }

    @RestController
    @RequestMapping("/api")
    static class AuthController {
        private final UserRepository users;
        AuthController(UserRepository users) { this.users = users; }

        /** Who is logged in? The frontend uses this to show/hide Owner-only parts. */
        @GetMapping("/me")
        MeResponse me(Authentication auth) {
            return users.findByEmail(auth.getName())
                    .map(MeResponse::of)
                    .orElseThrow(() -> new ApiException("User not found"));
        }
    }

    /**
     * Staff account management — Owner only (see SecurityConfig).
     * There is no public register page: only the Owner creates Staff logins.
     */
    @RestController
    @RequestMapping("/api/users")
    static class UserController {
        private final UserRepository users;
        private final PasswordEncoder encoder;
        UserController(UserRepository users, PasswordEncoder encoder) {
            this.users = users;
            this.encoder = encoder;
        }

        @GetMapping
        List<UserResponse> list() {
            return users.findAllByOrderByRoleAscNameAsc().stream()
                    .map(UserResponse::of).toList();
        }

        @PostMapping
        ResponseEntity<UserResponse> createStaff(@Valid @RequestBody StaffRequest req) {
            String email = req.email().trim().toLowerCase();
            if (users.findByEmail(email).isPresent()) {
                throw new ApiException("An account with this email already exists");
            }
            AppUser saved = users.save(new AppUser(req.name().trim(), email,
                    encoder.encode(req.password()), AppUser.Role.STAFF));
            return ResponseEntity.status(HttpStatus.CREATED).body(UserResponse.of(saved));
        }

        private AppUser currentUser(Authentication auth) {
            return users.findByEmail(auth.getName())
                    .orElseThrow(() -> new ApiException("User not found"));
        }

        /**
         * Upload your own profile photo (Owner and Staff both — see
         * SecurityConfig exception for this path). Saved in
         * uploads/profiles/ with a safe unique name; replacing deletes
         * the old file. The avatar then shows this photo everywhere.
         */
        @PostMapping("/me/photo")
        MeResponse uploadMyPhoto(@RequestParam("photo") MultipartFile photo,
                                 Authentication auth) throws java.io.IOException {
            AppUser me = currentUser(auth);
            String extension = photoExtension(photo);
            java.nio.file.Path folder = java.nio.file.Paths.get(
                    com.stockpilot.config.WebConfig.PROFILE_UPLOAD_DIR);
            java.nio.file.Files.createDirectories(folder);
            // Safe unique name: never trust the uploaded file's own name.
            String fileName = "user-" + me.getId() + "-" + UUID.randomUUID() + extension;
            photo.transferTo(folder.resolve(fileName).toAbsolutePath().toFile());
            deleteUploadedFile(me.getPhotoUrl(), "/uploads/profiles/",
                    com.stockpilot.config.WebConfig.PROFILE_UPLOAD_DIR);
            me.setPhotoUrl("/uploads/profiles/" + fileName);
            return MeResponse.of(users.save(me));
        }

        /** Remove your profile photo; the letter avatar comes back. */
        @DeleteMapping("/me/photo")
        MeResponse removeMyPhoto(Authentication auth) {
            AppUser me = currentUser(auth);
            deleteUploadedFile(me.getPhotoUrl(), "/uploads/profiles/",
                    com.stockpilot.config.WebConfig.PROFILE_UPLOAD_DIR);
            me.setPhotoUrl(null);
            return MeResponse.of(users.save(me));
        }
    }

    @RestController
    @RequestMapping("/api/products")
    static class ProductController {
        private final ProductRepository products;
        ProductController(ProductRepository products) { this.products = products; }

        @GetMapping
        List<ProductResponse> list(@RequestParam(defaultValue = "") String search, Authentication auth) {
            List<Product> found = search.isBlank()
                    ? products.findAllByOrderByNameAsc()
                    : products.findByNameContainingIgnoreCaseOrCategoryContainingIgnoreCaseOrSkuContainingIgnoreCaseOrderByNameAsc(search, search, search);
            boolean owner = isOwner(auth);
            return found.stream().map(p -> ProductResponse.of(p, owner)).toList();
        }

        /** Blank photo URL means "no photo" -> store null, page shows letter placeholder. */
        static String cleanImageUrl(String url) {
            return (url == null || url.isBlank()) ? null : url.trim();
        }

        @PostMapping
        ResponseEntity<ProductResponse> create(@Valid @RequestBody ProductRequest req, Authentication auth) {
            Product product = new Product(req.sku(), req.name(), req.category(), req.costPrice(),
                    req.sellingPrice(), req.stockQuantity(), req.lowStockLimit());
            product.setImageUrl(cleanImageUrl(req.imageUrl()));
            Product saved = products.save(product);
            if (saved.getSku() == null || saved.getSku().isBlank()) {
                saved.setSku("SP-" + (1000 + saved.getId())); // auto SKU, e.g. SP-1009
                saved = products.save(saved);
            }
            return ResponseEntity.status(HttpStatus.CREATED).body(ProductResponse.of(saved, isOwner(auth)));
        }

        @PutMapping("/{id}")
        ProductResponse update(@PathVariable Long id, @Valid @RequestBody ProductRequest req, Authentication auth) {
            Product p = products.findById(id).orElseThrow(() -> new ApiException("Product not found"));
            if (req.sku() != null && !req.sku().isBlank()) p.setSku(req.sku());
            p.setName(req.name());
            p.setCategory(req.category());
            // Staff cannot see cost price, so a Staff edit must not wipe it.
            if (isOwner(auth)) p.setCostPrice(req.costPrice());
            p.setSellingPrice(req.sellingPrice());
            p.setStockQuantity(req.stockQuantity());
            p.setLowStockLimit(req.lowStockLimit());
            p.setImageUrl(cleanImageUrl(req.imageUrl())); // blank clears the photo
            return ProductResponse.of(products.save(p), isOwner(auth));
        }


        /**
         * Upload your own photo for a product (file from the computer).
         * Same permission as product create/update: Owner and Staff both.
         * The file is saved in uploads/products/ and imageUrl points to it,
         * so it wins over the auto photo everywhere the product is shown.
         */
        @PostMapping("/{id}/photo")
        ProductResponse uploadPhoto(@PathVariable Long id,
                                    @RequestParam("photo") MultipartFile photo,
                                    Authentication auth) throws java.io.IOException {
            Product product = products.findById(id)
                    .orElseThrow(() -> new ApiException("Product not found"));
            String extension = photoExtension(photo);
            java.nio.file.Path folder = java.nio.file.Paths.get(
                    com.stockpilot.config.WebConfig.UPLOAD_DIR);
            java.nio.file.Files.createDirectories(folder);
            // Safe unique name: never trust the uploaded file's own name.
            String fileName = "product-" + id + "-" + UUID.randomUUID() + extension;
            photo.transferTo(folder.resolve(fileName).toAbsolutePath().toFile());

            // Remove the previous uploaded photo file, if there was one.
            deleteUploadedFile(product.getImageUrl(), "/uploads/products/",
                    com.stockpilot.config.WebConfig.UPLOAD_DIR);
            product.setImageUrl("/uploads/products/" + fileName);
            return ProductResponse.of(products.save(product), isOwner(auth));
        }

        @DeleteMapping("/{id}") // Owner only (see SecurityConfig)
        ResponseEntity<Map<String, Boolean>> delete(@PathVariable Long id) {
            if (!products.existsById(id)) throw new ApiException("Product not found");
            try {
                products.deleteById(id);
            } catch (org.springframework.dao.DataIntegrityViolationException e) {
                throw new ApiException("This product is used in old bills, so it cannot be deleted");
            }
            return ResponseEntity.ok(Map.of("ok", true));
        }
    }

    @RestController
    @RequestMapping("/api/customers")
    static class CustomerController {
        private final CustomerRepository customers;
        private final SaleRepository sales;
        CustomerController(CustomerRepository customers, SaleRepository sales) {
            this.customers = customers;
            this.sales = sales;
        }

        @GetMapping
        List<CustomerResponse> list(@RequestParam(defaultValue = "") String search) {
            List<Customer> found = search.isBlank()
                    ? customers.findAllByOrderByNameAsc()
                    : customers.findByNameContainingIgnoreCaseOrPhoneContainingOrderByNameAsc(search, search);
            return found.stream()
                    .map(c -> CustomerResponse.of(c, sales.totalDueOfCustomer(c.getId())))
                    .toList();
        }

        @PostMapping
        ResponseEntity<CustomerResponse> create(@Valid @RequestBody CustomerRequest req) {
            Customer saved = customers.save(new Customer(req.name(), req.phone(), req.address()));
            return ResponseEntity.status(HttpStatus.CREATED)
                    .body(CustomerResponse.of(saved, BigDecimal.ZERO));
        }

        @PutMapping("/{id}")
        CustomerResponse update(@PathVariable Long id, @Valid @RequestBody CustomerRequest req) {
            Customer c = customers.findById(id).orElseThrow(() -> new ApiException("Customer not found"));
            c.setName(req.name());
            c.setPhone(req.phone());
            c.setAddress(req.address());
            return CustomerResponse.of(customers.save(c), sales.totalDueOfCustomer(id));
        }


        @DeleteMapping("/{id}") // Owner only (see SecurityConfig)
        ResponseEntity<Map<String, Boolean>> delete(@PathVariable Long id) {
            if (!customers.existsById(id)) throw new ApiException("Customer not found");
            if (sales.totalDueOfCustomer(id).compareTo(BigDecimal.ZERO) > 0) {
                throw new ApiException("This customer still has pending credit due, so cannot be deleted");
            }
            try {
                customers.deleteById(id);
            } catch (org.springframework.dao.DataIntegrityViolationException e) {
                throw new ApiException("This customer has old bills, so cannot be deleted");
            }
            return ResponseEntity.ok(Map.of("ok", true));
        }
    }

    @RestController
    @RequestMapping("/api/bills")
    static class BillController {
        private final BillingService billing;
        private final SaleRepository sales;
        BillController(BillingService billing, SaleRepository sales) {
            this.billing = billing;
            this.sales = sales;
        }

        @PostMapping
        ResponseEntity<BillResponse> create(@Valid @RequestBody BillRequest req) {
            Sale sale = billing.createBill(req);
            return ResponseEntity.status(HttpStatus.CREATED).body(BillResponse.of(sale));
        }

        @GetMapping("/{id}")
        @Transactional(readOnly = true)
        BillResponse get(@PathVariable Long id) {
            return sales.findById(id).map(BillResponse::of)
                    .orElseThrow(() -> new ApiException("Bill not found"));
        }
    }

    @RestController
    @RequestMapping("/api/credit")
    static class CreditController {
        private final CustomerRepository customers;
        private final SaleRepository sales;
        private final PaymentRepository payments;
        private final PaymentService paymentService;

        CreditController(CustomerRepository customers, SaleRepository sales,
                         PaymentRepository payments, PaymentService paymentService) {
            this.customers = customers;
            this.sales = sales;
            this.payments = payments;
            this.paymentService = paymentService;
        }

        /** Customers who still owe money, biggest due first. */
        @GetMapping
        List<CreditCustomerResponse> pendingCredit() {
            return customers.findAll().stream()
                    .map(c -> new CreditCustomerResponse(c.getId(), c.getName(), c.getPhone(),
                            sales.totalDueOfCustomer(c.getId())))
                    .filter(c -> c.totalDue().compareTo(BigDecimal.ZERO) > 0)
                    .sorted((a, b) -> b.totalDue().compareTo(a.totalDue()))
                    .toList();
        }

        @PostMapping("/payments")
        ResponseEntity<List<PaymentResponse>> recordPayment(@Valid @RequestBody PaymentRequest req) {
            List<PaymentResponse> created = paymentService.recordPayment(req).stream()
                    .map(PaymentResponse::of).toList();
            return ResponseEntity.status(HttpStatus.CREATED).body(created);
        }

        @GetMapping("/customers/{id}/payments")
        List<PaymentResponse> paymentHistory(@PathVariable Long id) {
            return payments.findByCustomerIdOrderByPaymentDateDescIdDesc(id).stream()
                    .map(PaymentResponse::of).toList();
        }
    }

    @RestController
    @RequestMapping("/api")
    static class DashboardReportController {
        private final ReportService reports;
        DashboardReportController(ReportService reports) { this.reports = reports; }

        @GetMapping("/dashboard")
        DashboardResponse dashboard(Authentication auth) {
            return reports.dashboard(isOwner(auth));
        }

        @GetMapping("/reports/sales") // Owner only (see SecurityConfig)
        ReportResponse salesReport(
                @RequestParam(required = false) @DateTimeFormat(iso = DateTimeFormat.ISO.DATE) LocalDate from,
                @RequestParam(required = false) @DateTimeFormat(iso = DateTimeFormat.ISO.DATE) LocalDate to) {
            return reports.salesReport(from, to);
        }
    }
}
