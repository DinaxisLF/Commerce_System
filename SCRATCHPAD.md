# Scratchpad

Running log of changes, newest first. One entry per branch: what changed, any API or DB impact, and test status.

## feature/shared-stock (2026-12-28)
- **Products can share stock:** new optional `stockProductId` on products, set on create only. Taco C/Carne can point to Taco Sencillo, so selling 2 of one and 3 of the other takes 5 from the same stock in one transaction. Each keeps its own name and price.
- **API:** `POST /products` accepts `stockProductId`; every product response includes it, and a linked product's `stock` is the shared stock. Adjustments work from either product, both return the same movement history, and `/products/low-stock` leaves linked products out.
  - New errors: a linked product can't have its own initial stock (400), can't point to another linked product (400), or to a missing one (404).
- **DB:** new nullable `products.stock_product_id`, added on startup. Nothing to drop.
- **Postman:** no required changes. To create a linked product, add `stockProductId` to "Create Product".
- **UI:** the work for the app is in `docs/SHARED_STOCK_UI.md`. The cart must count linked products together.
- Tests: 73/73 (`*ServiceTest,*SecurityTest`), 3 new. Also checked over HTTP on a throwaway Postgres 17: upgrading an existing database, the 2 + 3 order, rejecting it whole with 4 left, canceling, and 200 mixed orders sent 6 at a time (no failures, exact stock).

## feature/supabase-postgres (2026-12-28)
- **Database moved from MySQL to Postgres on Supabase** (`Tortas_DB`). Only the driver, config and indexes changed; ids, enums, money, queries and locks are the same.
- **Private schema:** tables live in `pos` (created on startup), not `public`, where Supabase's public API roles would get full access, including password hashes.
- **Indexes** on the foreign keys we query by (MySQL created them automatically, Postgres doesn't). Timestamps are stored in UTC.
- **Config (.env):** `DB_URL` is now required (`jdbc:postgresql://<host>:5432/postgres?sslmode=require`); `DB_USERNAME` defaults to `postgres`.
- **DB:** starts empty, no MySQL data copied. The first start creates the tables and the first admin.
- **Postman:** no request changes. Log in again and recreate the test data, since ids restart.
- **Speed:** each query takes about 70 ms from the dev machine, so a 4-item order takes about 1.7 s, and simultaneous orders sharing a product wait for each other (up to about 5 s with 4 requests at a time). Hosting the backend near the database (`us-west-2`) should fix most of it.
- Tests: 70/70 (`*ServiceTest,*SecurityTest`). Also checked over HTTP on a temporary Supabase schema: the full order flow, 48 simultaneous orders, 4 simultaneous payments on each of 12 sub-orders (each charged once), and creating while canceling. No deadlocks, and stock matched the movement log.

## fix/order-deadlock (2026-12-28)
- **Fix: simultaneous orders for the same product often failed with 409.** Inserting the items took shared locks on the products, then the stock update needed exclusive ones, so two orders deadlocked. `createOrder` and both cancels now lock their products first, in id order (`ProductRepository.lockAllByIds`), so they wait for each other instead.
- No API, DB or Postman changes. The 409 "please retry" response stays as a safety net.
- Tests: 70/70 (`*ServiceTest,*SecurityTest`), 2 new in `OrderServiceTest`.
- Also checked over HTTP on a throwaway MySQL, 200 two-product orders sent 6 at a time: before, 109 failed with 409; after, none. Creating and canceling at the same time also had no failures, and stock matched the movement log.
## fix/concurrent-writes (2026-12-28)
- **Fix: a sub-order could be charged twice.** Simultaneous status changes on one order (pay, cancel, complete) all read `PENDING` and each went through. `OrderService` now loads the order with `OrderRepository.findByIdForUpdate` (row lock), so they run one after the other and the late one gets the usual 400 "Sub-order is already COMPLETED and cannot be changed".
- **Fix: editing or deactivating a product could undo a sale's stock change.** The save wrote every column, including the stock read earlier. `Product` is now `@DynamicUpdate` (only changed columns are written), and `updateProduct`/`deleteProduct` are `@Transactional`.
- No API, DB or Postman changes.
- Tests: 68/68 (`*ServiceTest,*SecurityTest`). `OrderServiceTest` now only stubs the locking lookup, so a status change without the lock fails.
- Also checked over HTTP on a throwaway MySQL, 4 simultaneous payments per sub-order: before, 112 of 144 sub-orders were charged 2 or 3 times; after, 154 of 154 were charged once.

## fix/products-api (2026-12-21)
- **Fix: `POST /products` could overwrite an existing product.** It saved the request entity as-is, so a body with `"id": 1` replaced product 1. The id is now cleared before saving, so POST always creates.
- **Consistent product errors:** `GET`, `PUT` and `DELETE /products/{id}` now return `404 {status, message: "Product not found with id: X"}` instead of an empty body or plain text. `DELETE` now returns the deactivated product as JSON (was the text `Product deactivated`). Removed the unreachable 304 branch.
- No DB changes. Postman: the Products collection's DELETE now gets JSON back; no request changes needed.
- Tests: 68/68 (`*ServiceTest,*SecurityTest`), 3 new in `ProductServiceTest`.
- **Docs:** added `docs/API_REFERENCE.md`: the full API contract for the UI and for AI agents. It covers conventions (money, timestamps, dates, enums, nulls), auth flow and the permission matrix, every error body shape with a parsing snippet, all enums, the DB model per table, business rules, every endpoint (params, validation rules, response JSON from a real run, exact error messages), end-to-end flows, a client checklist and known limitations.
- `docs/SYSTEM_OVERVIEW.md`: corrected the error-format claim (validation errors are a `{field: message}` map) and linked the reference.

## feature/orders-by-day-session (2026-12-20)
- **Orders by day or session:** `GET /orders` now takes optional `sessionId`, `date` (YYYY-MM-DD) and `status`. With no params it returns today's orders; it never returns the whole history anymore.
  - `sessionId` and `date` together → 400. Unknown session → 404. Bad status → 400. Results are newest first.
  - **Removed** `GET /orders/status?status=X`; use `GET /orders?status=X` (scoped to today or a session).
  - New `CashSessionService.findById` (entity lookup, reused by `getById`); new `OrderRepository` finders by session and by `created_at` range. No DB changes.
- **Docs:** added `docs/SYSTEM_OVERVIEW.md` (what the backend does, rules, full endpoint table with roles, React Native screen design, known gaps), already reflecting the new order filters.
- **Postman:** Orders collection rebuilt: bearer `{{token}}` and `{{baseUrl}}`; Get Today's Orders, Today's Orders By Status, By Session, By Date, Session+Date (400), Get Order By ID. Removed its stale Create Order / Update Order Status (CANCELED) requests; that flow lives in SubOrders.
- Tests: 65/65 (`*ServiceTest,*SecurityTest`), 3 new in `OrderServiceTest`.

## feature/auth (2026-12-20)
- **Login:** `POST /auth/login {username, password}` returns `{token, username, role, expiresAt}`. It's the only public endpoint; everything else needs `Authorization: Bearer <token>`.
  - Stateless HS256 JWT built with Spring Security's own Nimbus support (no third-party JWT library). It expires after 12h (`JWT_EXPIRATION_HOURS`).
  - The user is reloaded on every request, so deactivating a user or changing a role applies immediately. The role comes from the DB, and the token's `role` claim is only for the frontend.
  - Unknown user, wrong password and inactive user all return the same 401.
- **Users:** new `AppUser` entity (`app_users`): username, BCrypt hash, role ADMIN/CASHIER, active.
  - `POST /users`, `GET /users` and `PATCH /users/{id} {password?, role?, active?}` are ADMIN only. Deactivating is the delete. An admin can't deactivate or demote themselves.
  - On startup, if `app_users` is empty, the first ADMIN is created from `ADMIN_USERNAME`/`ADMIN_PASSWORD`. The app refuses to start if they're missing while the table is empty.
- **Permissions:**
  - ADMIN only:
    - sessions: open, close, list, get by id
    - `POST /transactions/outcomes`
    - products: create, update, delete
    - `/users`
    - the new cancel endpoints
  - CASHIER and ADMIN:
    - orders: create and complete, sub-order payment
    - `GET /sessions/current`
    - stock adjustments, movements and low stock
    - product and transaction reads
  - 401 = missing, invalid or expired token, or a deactivated user. 403 = wrong role. Both return JSON `{status, message}`.
- **API change:** canceling moved to `POST /orders/{id}/cancel` and `POST /orders/{id}/suborders/{subOrderId}/cancel` (ADMIN, no body). The status PATCH endpoints now only accept `COMPLETED` (400 otherwise).
- **Audit:**
  - `createdBy` on orders, money transactions and stock movements. `openedBy`/`closedBy` on cash sessions.
  - Shown as a username in the order detail, transactions, movements and sessions.
- **CORS:** allows `CORS_ORIGIN` (default `http://localhost:5173`, comma-separated for several).
- **Config (.env):** `JWT_SECRET` (required, 32+ chars), `ADMIN_USERNAME`/`ADMIN_PASSWORD` (first run), optional `JWT_EXPIRATION_HOURS` and `CORS_ORIGIN`.
- **DB:** new `app_users` table, and new non-null `created_by` FKs on `orders`, `money_transactions` and `stock_movements`, plus `opened_by` on `cash_sessions`. **Drop `sub_order_items`, `sub_orders`, `money_transactions`, `stock_movements`, `orders` and `cash_sessions` before starting.**
- **Postman:**
  - New **Auth** collection: the logins save the token to the global `{{token}}`, plus user management.
  - SubOrders, Sessions, Transactions and Inventory now send bearer `{{token}}`. SubOrders uses the new cancel endpoints, including a new "Cancel Order" request.
  - **Orders** and **Products** (hand-made) still need Authorization → Bearer Token `{{token}}` set at collection level. In Orders, "Update Order Status" now only accepts `status=COMPLETED`; to cancel, use SubOrders → "Cancel Order".
- **Tests:** 62/62 pass with `./mvnw test -Dtest='*ServiceTest,*SecurityTest'`.
  - New `AuthServiceTest` (4, real encoder/decoder), `UserServiceTest` (6) and `EndpointSecurityTest` (9, `@WebMvcTest` with the real filter chain).
  - The existing service tests sign in a user with `TestAuth` and check the audit fields.

## feature/inventory (2026-12-20)
- **Stock movement log:** new `StockMovement` entity (`stock_movements` table) records product, delta (+/−), reason, note, the linked sub-order (for SALE and CANCEL) and the date.
  - Reasons: SALE and CANCEL are automatic; RESTOCK, WASTE and ADJUSTMENT are manual.
- **`InventoryService.change` is the only code that changes stock:** an atomic DB update (the overselling protection from feature/transactions) plus a log row. Stock can never go below zero.
  - `createOrder` logs a SALE per item after saving the order. Running out of stock still rolls back the whole order.
  - Canceling a sub-order or order logs CANCEL.
  - Creating a product with stock > 0 logs a RESTOCK "Initial stock". `stock` is now optional on create and defaults to 0.
- **API:**
  - New `POST /products/{id}/stock-adjustments {delta, reason, note?}` (201).
    - RESTOCK must be positive, WASTE negative, ADJUSTMENT either way, and delta can't be 0.
    - SALE and CANCEL are rejected as manual reasons.
    - Returns 400 if the stock would go below zero, 404 for an unknown product.
  - New `GET /products/{id}/stock-movements`: newest first, with `orderId`/`subOrderId`.
  - New `GET /products/low-stock?threshold=5`: active products at or below the threshold.
  - **Removed** `PUT /products/stock/{id}/{stock}`. `PUT /products/{id}` now ignores `stock`.
- **DB:** only the new `stock_movements` table. Nothing to drop.
- **Postman:** new **Inventory** collection. In **Products**, delete "Update Product Stock" (the endpoint is gone); the `stock` field in "Update Product" is now ignored.
- Not enforced yet: stock adjustments are open to CASHIER, which comes with feature/auth.
- Tests: 43/43 pass. New `InventoryServiceTest` (10) and `ProductServiceTest` (2). `OrderServiceTest` (17) now checks stock through `InventoryService`.

## feature/cash-session (2026-11-06)
- **Cash session (corte de caja):** new `CashSession` entity (`cash_sessions` table). Only one can be OPEN at a time.
  - `POST /sessions/open {openingCash}`: 201. Returns 400 if a session is already open.
  - `GET /sessions/current`: opening cash, sales and outcomes totals by payment method, and the live `expectedCash` (opening + cash IN − cash OUT). Returns 400 if no session is open.
  - `POST /sessions/current/close {countedCash, notes?}`: returns 400 while the session has PENDING orders. Stores expected cash, counted cash and `difference` (counted − expected, negative means missing cash).
  - `GET /sessions` (newest first) and `GET /sessions/{id}` (404 if missing): history.
- **Requires an open session:** creating an order, completing a sub-order (the sale) and registering an outcome all return 400 "No open cash session" without one. Each record is linked to the session.
- **DB:** new non-null `session_id` FK on `orders` and `money_transactions`, plus the new `cash_sessions` table. **Drop `sub_order_items`, `sub_orders`, `money_transactions` and `orders` before starting**, because ddl-auto can't add a non-null FK to existing rows.
- Not enforced yet: open and close are ADMIN only, which comes with feature/auth.
- **Postman:** new **Sessions** and **Transactions** collections in Tortas Backend. Open a session first or orders and outcomes fail.
- Tests: 31/31 pass. New `CashSessionServiceTest` has 7, `OrderServiceTest` has 17 (2 new), `TransactionServiceTest` has 7 (1 new).

## feature/transactions (2026-11-06)
- **Outcomes:** `POST /transactions/outcomes` with body `{category, amount, paymentMethod?, description}`.
  - Always saved as type OUT. `paymentMethod` defaults to CASH.
  - `SALE` is rejected, since sales come only from completing a sub-order.
  - New category `OTHER`, alongside SUPPLIES and WITHDRAWAL.
- **Listing:** `GET /transactions?from=YYYY-MM-DD&to=YYYY-MM-DD&type=IN|OUT`.
  - All parameters are optional. With no dates it returns today; with only `from` it returns that day. Both dates are inclusive.
  - Newest first. Sales include `subOrderId`.
- **Overselling protection:** stock is now changed with atomic DB updates (`ProductRepository.decrementStock` / `incrementStock`) instead of read-modify-save.
  - `decrementStock` only succeeds if `stock >= quantity`, so two cashiers can't both sell the last unit. The loser gets 400 "Product out of stock", and the whole order rolls back.
  - Restoring stock on cancel is also atomic, so it can't overwrite a concurrent sale.
  - A rare MySQL deadlock between two orders returns 409 "please retry" (new handler in `GlobalExceptionHandler`).
- **DB:** no schema changes.
- **Postman:** no Transactions collection yet.
- Tests: 21/21 pass. `OrderServiceTest` has 15 (3 new for atomic stock), and the new `TransactionServiceTest` has 6.

## feature/payments (2026-11-06)
- Paying a sub-order: marking it `COMPLETED` now requires a payment method (`CASH`, `CARD`, `TRANSFER`). CASH also requires `amountReceived` to be at least the subtotal, and the response includes `change`.
- Completing a sub-order saves a `MoneyTransaction` (IN / SALE) for the subtotal, linked to the sub-order. New `MoneyTransactionRepository`.
- An order can't be canceled once any sub-order is paid. Cancel the pending sub-orders and complete the order instead.
- **API change:** `PATCH /orders/{id}/suborders/{subOrderId}/status` now takes a JSON body `{status, paymentMethod, amountReceived}` instead of `?status=`.
- **DB:** new columns `sub_orders.payment_method` and `sub_orders.amount_received`, and in `money_transactions`, `payment_method` (non-null) and `sub_order_id`. Drop `money_transactions` if it already has rows.
- **Postman:** SubOrders collection updated. "Complete Sub-Order (Cash)", the new "Complete Sub-Order (Card)" and "Cancel Sub-Order" send the JSON body.
- Tests: 12/12 `OrderServiceTest` pass (5 new payment tests).

## fix/mysql-rollback (2026-11-06), merged in PR #2
- Reverted the Postgres migration back to MySQL (driver, `IDENTITY` ids, `Timestamp` dates).
- DB credentials come from a gitignored `.env` (`DB_URL`, `DB_USERNAME`, `DB_PASSWORD`) via `spring.config.import`.

## feature/suborders-crud (2026-11-03), merged in PR #1
- Added `PATCH /orders/{id}/suborders/{subOrderId}/status` and `GET /orders/{id}` (full detail).
- Status rules: changes only from PENDING, and COMPLETED/CANCELED are final. An order completes only when all its active sub-orders are completed. Canceling restores stock.
- Missing records return 404.
- Item `notes`.
- Money is `BigDecimal`.
- Products are soft-deleted.
- Fixed a Lombok `@Data` recursion between entities.
- Tests: 7 `OrderServiceTest` pass.
