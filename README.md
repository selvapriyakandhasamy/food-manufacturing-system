# Food Factory Order-to-Audit System (MVP)

A runnable internship prototype for a small packaged-snacks manufacturer. It demonstrates a single transaction flow across purchases, BOM-based production, inventory ledger, sales orders, approval, GST invoice, dispatch, payments and basic reports.

## Stack
- Java 17 + Spring Boot 3.3
- H2 file database (no separate database installation required)
- Responsive HTML/CSS/JavaScript served by Spring Boot

This deliberately keeps the prototype easy to run locally. H2 can later be replaced with MySQL; the backend uses JDBC and a relational schema.

## Run
1. Install JDK 17 and Maven.
2. From this folder run `mvn spring-boot:run`.
3. Open http://localhost:8080.
4. The database is created in `./data/` and seeded on first run.

## Demo roles
Use the role selector in the top-right. Roles: SALESMAN, ADMIN, PRODUCTION, OWNER, AUDITOR. API endpoints check the role header for core write operations. The selector is a demo convenience, NOT production-grade authentication. A real deployment must use Spring Security, password hashing, JWT/session management and server-side role assignment.

## Benchmark walkthrough
The initial seed data contains:
- Flour 100 kg at ₹42/kg
- Oil 30 L at ₹140/L
- Spice mix 5 kg at ₹200/kg
- Pouches 500 at ₹2.50
- Cartons 30 at ₹15
- Finished Murukku 200 g: 50 packets
- BOM: flour 40 kg, oil 10 L, spice 1.2 kg, 200 pouches, 10 cartons

Run:
1. Inventory → purchase 60 kg Flour at ₹45/kg.
2. Production → enter flour 40, oil 10.5, spice 1.2, pouches 194, cartons 9, good output 188, damaged pouches 6, labour 1200, gas/power 600.
3. Sales → create Retailer A order for 150, approve, invoice, dispatch.
4. Sales → create Distributor B order for 120 and approve; it should show 32 packet shortage.
5. Record ₹4,000 payment for Retailer A.
6. Reports → review totals, runs, outstanding and audit trail. Download CSV.

## Important assumptions / known gaps
- This is a prototype, not a legally certified GST/accounting product. The demo invoice uses placeholder GSTIN and HSN. Replace with validated business/customer GST details and tax rules before real use.
- Intra-state tax uses 2.5% CGST + 2.5% SGST; inter-state tax uses 5% IGST. The demo exercise assumes 5%.
- Tamil Nadu vs Karnataka is used to decide place of supply. The invoice endpoint expects customer state data; the demo customer state field should be populated in the order record in a production-quality version.
- Stock is ledger-derived from opening, purchase, issue, production-in and dispatch movements. No user-editable stock balance is stored.
- Weighted-average costing is used for opening and purchase receipts before a production issue. Flour's weighted-average rate is ₹43.125/kg after the 60 kg purchase.
- Pouch usage is entered as 194 (188 good packets + 6 damaged pouches). The prompt's expected pouch closing balance is 306.
- Costing includes actual raw materials, packaging, labour and gas/power. The app shows cost per good packet.
- Invoice print page can be printed or saved as PDF using the browser. CSV export is included. Excel, ageing, returns, partial dispatch, offline sync, batch/expiry and Tally export are not implemented.
- Role selection is a demo simulation, not secure authentication. Add Spring Security before deployment.
- H2 is used for easy local setup; production deployment should use MySQL/PostgreSQL, transactions, tests, backups and proper authorization.
- The app is intentionally scoped as an MVP. Review and test every workflow before submitting.

## Design note
### Core entities
`stock_items` stores item master data. `movements` is the stock ledger and records opening, purchase, issue, production-in and dispatch movements with source references. `products` and `bom` define finished products and standard recipe quantities. `orders`, `invoices` and `payments` represent the sales loop. `runs` and `run_actuals` record production output and planned/actual consumption. `audit_logs` records key actions.

### Stock equation
For each item: opening + purchase + production-in + returns + adjustment-in − issue − dispatch − adjustment-out = current balance. The balance endpoint aggregates movements rather than allowing direct balance edits.

### Variance
Yield variance % = (actual good packets − expected packets) / expected packets × 100. Material variance % = (actual consumption − BOM standard consumption) / BOM standard consumption × 100. A threshold of 3% is used for alerts in the interface.

### Costing
Prototype cost = actual raw/packaging usage × rate + direct labour + gas/power. Cost per packet = total run cost / good packets. The final submission should implement weighted-average material valuation and document how damaged packaging is expensed.

## Suggested next improvements
1. Add automated tests for stock, tax, production variance and cost calculations.
2. Use `@Transactional` on every multi-step posting operation.
3. Replace demo role selector with Spring Security.
4. Add invoice cancellation via credit note, immutable posted invoices and detailed audit history.
5. Add full GSTIN/HSN/place-of-supply validation and downloadable PDF generation.


## CSV export correction
The sales CSV export uses valid Java newline literals (`\n`) and quotes customer/state text fields so commas in names do not break the CSV columns.

This is an internship prototype, not production-ready accounting software. Demo role selection is not secure authentication, and GST values/master data must be reviewed by a qualified accountant before real use.
