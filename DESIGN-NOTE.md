# Design Note — Food Factory Order-to-Audit MVP

## Architecture
A Spring Boot application serves a responsive browser UI and REST API. H2 persists the relational data locally. The UI is role-oriented; write endpoints enforce a role header for demonstration. Replace this demo mechanism with Spring Security before any real deployment.

## Data model
- `stock_items`: item master (raw, packaging, finished goods)
- `movements`: immutable stock movement ledger with source document
- `products`, `bom`: finished product and standard recipe
- `orders`, `invoices`, `payments`: sales and collections
- `runs`, `run_actuals`: production runs and actual material consumption
- `audit_logs`: actor, action, detail and timestamp

## Stock and BOM
Stock is derived by summing ledger movements. A production run issues raw and packaging items and adds good finished packets. A dispatch issues finished goods. No endpoint directly overwrites an on-hand balance.

## Variance
Yield variance = (actual good output − BOM expected output) / expected output × 100. Material variance = (actual issue − BOM standard) / BOM standard × 100. A 3% threshold is the intended alert threshold.

## Costing
Run cost = actual material and packaging consumption at the chosen valuation rate + labour + gas/power. Cost per packet = run cost / actual good packets. For the final evaluated version, use weighted-average rates and add tests proving each benchmark calculation.
