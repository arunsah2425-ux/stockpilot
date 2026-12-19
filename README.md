# StockPilot — Smart Inventory, Billing & Credit Management System

A full-stack inventory and billing system for small shops that manages products,
stock, invoices, customer credit due, payments, and sales reports.

Built for local shops, grocery stores, electronics shops and small businesses
that still track stock, bills and credit due in a paper register.

<!-- Add screenshots here after running the app:
![Dashboard](screenshots/dashboard.png)
![Billing / POS](screenshots/billing.png)
![Inventory](screenshots/inventory.png)
-->

## Features

- **Owner / Staff login** with BCrypt-hashed passwords and role-based access
  (Staff cannot see profit reports or delete records). There is **no public
  register page** — only the Owner can create Staff accounts from the
  **Staff** page (name + email + password; duplicate email is rejected)
- **Profile photo** — click your avatar/name (sidebar or top bar) → **My
  Profile** → **Upload Photo** to put your own photo on your account
  (Owner and Staff both; JPG/PNG/GIF/WEBP/BMP up to 5 MB, saved in
  `uploads/profiles/`; **Remove Photo** brings back the letter avatar)
- **Dashboard** — today's sale, month sale, total products, low-stock count,
  total credit due, last-7-days sales chart, top products, recent bills
- **Billing / POS screen** — click product cards (with product photo) to build a cart, quantity +/−,
  customer select or walk-in, **quick Add Customer** button beside the customer
  dropdown (name required, phone optional — the new customer is auto-selected
  on the bill), payment types: **Cash / UPI / Credit / Partial**,
  received & due amount, keyboard-friendly product search (Enter adds first match)
- **QR scanner** — **Scan QR** button on the Billing page opens the camera
  (html5-qrcode) and adds the product whose SKU label is scanned; every
  product row in Inventory has a **QR** button that shows a printable QR
  label for its SKU (print it, stick it on the product, scan at billing).
  Camera needs permission and a secure page (localhost works); typing the
  SKU in search + Enter always works as a fallback
- **Inventory** — product CRUD with SKU code, category, cost/selling price,
  stock quantity, low-stock alert limit and a product photo — **upload your
  own photo** from the computer (Add/Edit form, JPG/PNG/GIF/WEBP/BMP up to
  5 MB, saved in the `uploads/products/` folder and served at
  `/uploads/products/...`), or give a **photo URL** (shown on
  billing cards and as inventory thumbnail; uploaded/manual photo wins, and
  if both are blank, an **auto photo is searched by product name** on
  Wikimedia Commons (free, cached in the browser after the first load);
  until it loads — or if none is found / there is no internet — a premium
  gradient placeholder with the product initial and name is shown, so a
  card never shows a broken or wrong image); stat cards (Total / Low Stock /
  Out of Stock / Categories); search + category/status filters;
  colored status badges (In Stock / Low Stock / Out of Stock)
- **Stock safety** — billing more than available stock is blocked with a clear
  error; bill creation is a database **transaction** (bill + stock decrease +
  due record happen together, or not at all)
- **Invoice page** with Print / Save-as-PDF
- **Credit / Due page** — pending due per customer, take payments
  (oldest bill cleared first — FIFO), full payment history
- **Sales report (Owner only)** — date range, Cash/UPI/Credit/Partial totals,
  due in period, and **profit** = (selling − cost) × quantity
- Demo data is seeded on first run (Indian shop products, customers, sample
  bills), so the dashboard looks alive immediately

## Tech Stack

| Part | Technology |
|---|---|
| Backend | Java 17 + Spring Boot 3 (Web, Data JPA, Security) |
| Frontend | HTML + CSS + JavaScript (static pages served by Spring Boot) |
| Database | MySQL 8 |
| Build tool | Maven |
| Password safety | BCrypt hash |

Architecture: Spring Boot REST API (`/api/...`) + static HTML/CSS/JS frontend
in the same project — one command runs everything.

```
stockpilot/
├── pom.xml
├── README.md
└── src/
    ├── main/
    │   ├── java/com/stockpilot/
    │   │   ├── controller/    REST API endpoints
    │   │   ├── service/       billing / payment / report logic
    │   │   ├── repository/    database queries (Spring Data JPA)
    │   │   ├── model/         6 table entities
    │   │   ├── dto/           JSON request/response shapes
    │   │   └── config/        security + demo data seeder
    │   └── resources/
    │       ├── application.properties
    │       └── static/        HTML, CSS, JavaScript pages
    └── test/                  API integration tests (H2 profile)
```

## How to Run

**Prerequisites:** JDK 17+, Maven 3.9+, MySQL 8 running locally.

1. Create the database in MySQL:
   ```sql
   CREATE DATABASE stockpilot;
   ```
2. Open `src/main/resources/application.properties` and set your MySQL password:
   ```properties
   spring.datasource.password=YOUR_MYSQL_PASSWORD
   ```
   (Replace `YOUR_MYSQL_PASSWORD` with your own password. Never commit a real
   password to GitHub.)
3. Run the app from the project folder:
   ```bash
   mvn spring-boot:run
   ```
4. Open in browser: **http://localhost:8080**

Tables are created automatically on first run, and demo data is seeded.

### Login

Try the read-only demo account to look around:

| Role | Email | Password |
|---|---|---|
| Demo (view only) | `demo@stockpilot.local` | `demo123` |

Demo Mode can view everything but cannot change any data. Owner login
is private and set by the shop owner — it is not published here. The
Owner creates Staff accounts from the **Staff** page inside the app.
Never share owner passwords publicly.

### Run without MySQL (quick try / tests)

An in-memory H2 profile is included for trying the app or running tests:

```bash
mvn spring-boot:run -Dspring-boot.run.profiles=h2
mvn test
```

Data in H2 mode disappears when the app stops. Use MySQL for real data.

## Database Tables (6)

| Table | What it stores |
|---|---|
| `users` | Owner/Staff login, role, BCrypt password hash, profile photo |
| `products` | SKU, name, category, cost price, selling price, stock, low-stock limit, photo URL |
| `customers` | Name, phone, address |
| `sales` | Bill number, customer, date, total, paid, due, payment type |
| `sale_items` | Products in a bill, quantity, price **at bill time** |
| `payments` | Every credit instalment — customer, bill, amount, date |

Note: bill-time price is copied into `sale_items`, so changing a product's
price later never changes old bills or old profit.

## Key Logic

- **Transaction:** creating a bill saves the sale, decreases stock and records
  due in one `@Transactional` method — all or nothing.
- **Due:** `due = bill total − paid amount`. Later payments reduce due,
  clearing the oldest bill first (FIFO).
- **Profit:** `(selling price − cost price) × quantity`, Owner only.
- **Bill numbers:** `SP-1001`, `SP-1002`, …

## Roadmap (V2 ideas)

Barcode scanning, GST invoice, supplier/purchase entries, expiry-date alerts,
Excel report download, WhatsApp payment reminders.

## Public link + phone app (PWA)
StockPilot is an installable web app. After deploying on a public HTTPS
host, open the link on a phone and tap
**Install App** / **Add to Home Screen** — it installs like a normal app
with its own icon and full-screen window. The same public URL can later
be wrapped as an Android APK (TWA) with PWABuilder.
