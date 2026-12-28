# Tortas Ahogadas POS: API reference

Complete contract of the backend REST API, written for UI developers and AI coding agents. Everything here is taken from the code on `main`; if behavior and this document disagree, the code wins and this file must be fixed.

For the product view (what the system is for, app screens) see `SYSTEM_OVERVIEW.md`.

---

## 0. Quick facts (read first)

| Topic | Rule |
|---|---|
| Base URL | `http://<host>:8080` (local: `http://localhost:8080`; a phone on the LAN needs the server's LAN IP). No `/api` prefix, no versioning. |
| Format | JSON in and out. Send `Content-Type: application/json` on every request with a body. |
| Auth | `POST /auth/login` is the only public endpoint. Every other request needs `Authorization: Bearer <token>`. |
| Roles | `ADMIN` and `CASHIER`. ADMIN can do everything a CASHIER can. |
| IDs | Integers (auto increment). |
| Money | JSON numbers with up to 2 decimals (`50`, `50.0`, `50.00` all appear; treat them as the same). Format in the UI, never trust float math for anything you persist. Currency is MXN. |
| Timestamps | ISO-8601 UTC strings, e.g. `"2026-12-20T20:50:00.645Z"`. Convert to local time for display. |
| Dates (query params) | `YYYY-MM-DD`, interpreted in the **server's** time zone (day = 00:00:00 to 23:59:59.999999 server time). |
| Enums | Uppercase strings, exact values in section 3. Path/query `status` values are case-insensitive; enums inside JSON bodies must be uppercase. |
| Nulls | Fields are always present in responses; absent values are `null` (never omitted). |
| Pagination / sorting | None. Lists are small (one day / one session). Sort order is stated per endpoint. |
| Deletes | Nothing is hard-deleted. Products and users are deactivated (`active: false`). Orders are canceled. |

---

## 1. Authentication and authorization

### 1.1 Flow

1. `POST /auth/login` with `{username, password}` → `{token, username, role, expiresAt}`.
2. Store the token securely (Keychain / `expo-secure-store`, not AsyncStorage).
3. Send `Authorization: Bearer <token>` on every request.
4. The token expires at `expiresAt` (default 12 h after login). There is **no refresh endpoint**: on expiry, log in again.
5. There is **no logout endpoint**: logging out = deleting the token on the device.

### 1.2 What the server does on every request

The server validates the token signature and expiry, then **reloads the user from the database**. Consequences:

- Deactivating a user invalidates all their tokens immediately (next request → 401).
- Changing a user's role takes effect immediately, regardless of the `role` in the token.
- The `role` returned at login is for the UI only (to decide what to show). The server never trusts it.

### 1.3 Auth errors (body is always `{status, message}`)

| Status | `message` | When | UI action |
|---|---|---|---|
| 401 | `Invalid username or password` | Login failed: unknown user, wrong password **or inactive user** (deliberately indistinguishable) | Show the message on the login form |
| 401 | `Authentication required: missing, invalid or expired token` | Any protected endpoint without a valid token, or the user was deactivated | Clear the stored token, go to login |
| 403 | `You don't have permission to do this` | Valid user, wrong role | Show a toast; the UI should have hidden this action |

### 1.4 Permission matrix

| Capability | CASHIER | ADMIN |
|---|:-:|:-:|
| Login | ✅ | ✅ |
| See current cash session (`GET /sessions/current`) | ✅ | ✅ |
| Open / close cash session, list / get past sessions | ❌ | ✅ |
| List / read products, low stock, stock movements | ✅ | ✅ |
| Create / edit / deactivate products | ❌ | ✅ |
| Stock adjustments (restock, waste, adjustment) | ✅ | ✅ |
| Create orders, read orders | ✅ | ✅ |
| Complete (pay) sub-orders, complete orders | ✅ | ✅ |
| Cancel sub-orders or orders | ❌ | ✅ |
| List money transactions | ✅ | ✅ |
| Register outcomes (expenses / withdrawals) | ❌ | ✅ |
| Manage users | ❌ | ✅ |

---

## 2. Error responses

There are **three** error body shapes, and every error has a JSON body. The client should handle all of them:

**A. Business / auth errors** (most 400, 401, 403, 404, 409):
```json
{ "status": 400, "message": "No open cash session" }
```

**B. Bean Validation errors** (400 on a request body that fails field rules): a map of **field name → message**, no `status` key. Nested fields use dotted paths.
```json
{ "password": "Password must be 8 to 72 characters", "username": "Username must be 3 to 50 characters" }
{ "subOrders[0].items[0].quantity": "The quantity must be at least 1" }
```

**C. Framework errors** (400 for malformed JSON, wrong enum value in a body, wrong type in a path/query param; 405; 500): Spring's default body.
```json
{ "timestamp": "2026-12-20T20:49:24.695Z", "status": 400, "error": "Bad Request", "path": "/auth/login" }
```

Suggested client parsing:
```ts
function errorMessage(status: number, body: any): string {
  if (body && typeof body.message === 'string') return body.message;        // A
  if (body && typeof body === 'object' && !('status' in body))              // B
    return Object.values(body).join('\n');
  return 'Ocurrió un error, intenta de nuevo';                                // C
}
```

Other statuses:
- `409 Another order is updating the same products, please retry`: rare DB lock conflict when two orders hit the same products at the same moment. Safe to retry the same request once.

---

## 3. Enums

| Enum | Values | Notes |
|---|---|---|
| `Role` | `ADMIN`, `CASHIER` | |
| `Category` (product) | `TORTA`, `TACO`, `REFRESCO` | |
| `OrderStatus` | `PENDING`, `COMPLETED`, `CANCELED` | Used by orders **and** sub-orders. Note the spelling `CANCELED` (one L). |
| `PaymentMethod` | `CASH`, `CARD`, `TRANSFER` | Only `CASH` affects the drawer's expected cash. |
| `CashSessionStatus` | `OPEN`, `CLOSED` | |
| `TransactionType` | `IN`, `OUT` | `IN` = sale, `OUT` = outcome. |
| `TransactionCategory` | `SALE`, `SUPPLIES`, `WITHDRAWAL`, `OTHER` | `SALE` is created only by the system (paying a sub-order). Outcomes use the other three. |
| `StockMovementReason` | `SALE`, `CANCEL`, `RESTOCK`, `WASTE`, `ADJUSTMENT` | `SALE` / `CANCEL` are system-only (orders). Users send `RESTOCK` (+), `WASTE` (−), `ADJUSTMENT` (±). |

Suggested Spanish labels: TORTA "Torta", TACO "Taco", REFRESCO "Bebida"; PENDING "Pendiente", COMPLETED "Pagada/Completada", CANCELED "Cancelada"; CASH "Efectivo", CARD "Tarjeta", TRANSFER "Transferencia"; SUPPLIES "Insumos", WITHDRAWAL "Retiro", OTHER "Otro"; RESTOCK "Reabasto", WASTE "Merma", ADJUSTMENT "Ajuste", SALE "Venta", CANCEL "Cancelación".

---

## 4. Data model (Postgres, schema `pos`)

Money columns are `NUMERIC(10,2)`. Enums are stored as strings with a CHECK constraint. Timestamps are `TIMESTAMP(6)` in UTC.

```
app_users 1──* cash_sessions (opened_by, closed_by)
app_users 1──* orders, money_transactions, stock_movements (created_by)
cash_sessions 1──* orders
cash_sessions 1──* money_transactions
orders 1──* sub_orders 1──* sub_order_items *──1 products
sub_orders 1──0..1 money_transactions (the SALE created when it is paid)
products 1──* stock_movements *──0..1 sub_orders
```

### `app_users`
| Column | Type | Null | Notes |
|---|---|:-:|---|
| id | int PK | no | |
| username | varchar(50) UNIQUE | no | `[A-Za-z0-9._-]`, 3–50 chars |
| password_hash | varchar(255) | no | BCrypt. Never returned by the API. |
| role | enum Role | no | |
| is_active | boolean | no | default true |

### `cash_sessions`
| Column | Type | Null | Notes |
|---|---|:-:|---|
| id | int PK | no | |
| status | enum CashSessionStatus | no | Only one `OPEN` row at a time (enforced by the service). |
| opened_at | timestamp | no | |
| closed_at | timestamp | yes | set on close |
| opening_cash | decimal | no | |
| expected_cash | decimal | yes | frozen on close; while open the API computes it live |
| counted_cash | decimal | yes | set on close |
| difference | decimal | yes | `counted − expected`, set on close |
| notes | varchar(255) | yes | |
| opened_by | FK app_users | no | |
| closed_by | FK app_users | yes | |

### `products`
| Column | Type | Null | Notes |
|---|---|:-:|---|
| id | int PK | no | |
| name | varchar(255) | no | |
| category | enum Category | yes (API requires it) | |
| price | decimal | no | > 0 |
| stock | int | no | ≥ 0, default 0. Only changes through orders and stock adjustments. |
| is_active | boolean | yes | default true. Inactive = soft-deleted. |
| stock_product_id | FK products | yes | the product whose stock this one uses; `stock` stays 0 when set |

### `orders`
| Column | Type | Null | Notes |
|---|---|:-:|---|
| id | int PK | no | |
| total_amount | decimal | no | sum of non-canceled sub-order subtotals |
| created_at | timestamp | no | |
| status | enum OrderStatus | no | default PENDING |
| session_id | FK cash_sessions | no | the session open when it was created |
| created_by | FK app_users | no | |

### `sub_orders` (one per customer)
| Column | Type | Null | Notes |
|---|---|:-:|---|
| id | int PK | no | |
| order_id | FK orders | no | |
| customer_name | varchar(255) | no | |
| subtotal_amount | decimal | no | sum of its items |
| status | enum OrderStatus | no | default PENDING |
| payment_method | enum PaymentMethod | yes | set when paid |
| amount_received | decimal | yes | only for CASH |

### `sub_order_items`
| Column | Type | Null | Notes |
|---|---|:-:|---|
| id | int PK | no | |
| sub_order_id | FK sub_orders | no | |
| product_id | FK products | no | |
| quantity | int | no | ≥ 1 |
| unit_price | decimal | no | **price snapshot** at order time (later price changes don't affect it) |
| total_price | decimal | no | unit_price × quantity |
| notes | varchar(255) | yes | e.g. "bien ahogada" |

### `money_transactions`
| Column | Type | Null | Notes |
|---|---|:-:|---|
| id | int PK | no | |
| transaction_type | enum TransactionType | no | |
| category | enum TransactionCategory | no | |
| amount | decimal | no | always positive; the type gives the sign |
| payment_method | enum PaymentMethod | no | |
| description | varchar(255) | yes | sales get `Sale: order X, sub-order Y` |
| sub_order_id | FK sub_orders | yes | set for SALE |
| session_id | FK cash_sessions | no | |
| created_by | FK app_users | no | |
| created_at | timestamp | no | |

### `stock_movements`
| Column | Type | Null | Notes |
|---|---|:-:|---|
| id | int PK | no | |
| product_id | FK products | no | |
| delta | int | no | + adds stock, − removes stock |
| reason | enum StockMovementReason | no | |
| note | varchar(255) | yes | product creation logs `Initial stock` |
| sub_order_id | FK sub_orders | yes | set for SALE / CANCEL |
| created_by | FK app_users | no | |
| created_at | timestamp | no | |

---

## 5. Business rules the UI must respect

### 5.1 Cash session (the register)
- At most **one** session is `OPEN`. Opening another → 400.
- **Requires an open session**: creating orders, paying sub-orders, registering outcomes. Without one → `400 No open cash session`.
- **Does not require one**: reading anything, canceling orders, stock adjustments, product and user management.
- `expectedCash = openingCash + Σ CASH sales − Σ CASH outcomes`. CARD and TRANSFER never affect it.
- Closing requires **no PENDING orders in the session** (complete or cancel them first) and computes `difference = countedCash − expectedCash` (negative = cash missing). A closed session is final and its numbers are frozen.

### 5.2 Orders and sub-orders
- An order has ≥ 1 sub-order; each sub-order has ≥ 1 item. One sub-order = one customer who pays separately.
- Creating an order **takes stock immediately**. If any product lacks stock, nothing is created (400 `Not enough stock for: <name>`). Inactive products can't be ordered (400 `Product not available: <name>`).
- Prices are copied into the items at creation (`unitPrice`); totals are computed by the server.
- Status machine (same for orders and sub-orders):
  ```
  PENDING ──▶ COMPLETED   (final)
     └──────▶ CANCELED    (final)
  ```
  Anything not PENDING can't change: `400 Order is already COMPLETED and cannot be changed` (or `Sub-order ...`).
- **Paying a sub-order** = completing it: `paymentMethod` required; for `CASH`, `amountReceived ≥ subtotalAmount` and the response gives `change`. It records an `IN / SALE` money transaction in the open session.
- **Canceling a sub-order** (ADMIN): restores its stock (CANCEL movements) and subtracts its subtotal from the order total. Only while the sub-order and the order are PENDING.
- **Completing an order**: every non-canceled sub-order must be COMPLETED and at least one must exist. If all were canceled, cancel the order instead.
- **Canceling an order** (ADMIN): only if **no sub-order is paid**. Restores stock for every non-canceled sub-order. If some are already paid, cancel the remaining pending ones and complete the order.
- Orders don't move to another session; a session can't close while it holds pending orders.

### 5.3 Inventory
- Stock never goes below 0. Every change writes a `stock_movements` row with the user.
- Manual adjustments: `RESTOCK` delta > 0, `WASTE` delta < 0, `ADJUSTMENT` any non-zero delta. `SALE`/`CANCEL` are rejected (system-only).
- `PUT /products/{id}` ignores `stock`. To change stock use stock adjustments.
- **Shared stock:** a product with `stockProductId` uses that product's stock. Sales, cancels and adjustments of either one change the same stock, and the movement belongs to the product that holds it. The UI work is in [`SHARED_STOCK_UI.md`](SHARED_STOCK_UI.md).
- Creating a product with `stock > 0` logs a `RESTOCK` movement with note `Initial stock`.

### 5.4 Money
- Outcomes (`OUT`) are ADMIN only, need an open session, category `SUPPLIES` / `WITHDRAWAL` / `OTHER`, payment method defaults to `CASH`.
- Sales (`IN`/`SALE`) are never created directly; they come from paying sub-orders. Canceling is only possible before paying, so there are no refunds.

### 5.5 Users
- Usernames are unique (409 on duplicates) and can't be changed.
- An admin can't deactivate or demote **their own** user (400).
- Deactivating a user is the delete; it logs them out everywhere immediately.

---

## 6. Endpoints

Legend: **Role** = minimum role. All bodies are JSON. "Errors" lists the specific cases; any endpoint can also return 401 (token) and the validation / framework errors of section 2.

### 6.1 Auth

#### `POST /auth/login` (public)
Request:
```json
{ "username": "admin", "password": "secret123" }
```
| Field | Rules |
|---|---|
| username | required, not blank |
| password | required, not blank |

`200`:
```json
{ "token": "eyJhbGciOiJIUzI1NiJ9...", "username": "admin", "role": "ADMIN", "expiresAt": "2026-12-21T08:49:58.590624500Z" }
```
Errors: `401 Invalid username or password`.

The JWT payload contains `iss: "tt-backend"`, `sub: <username>`, `iat`, `exp`, `role`. The UI can rely on the login response instead of decoding it.

### 6.2 Users (ADMIN)

User object:
```json
{ "id": 2, "username": "cajero1", "role": "CASHIER", "active": true }
```

#### `GET /users`
`200`: array of users, sorted by username A→Z.

#### `POST /users`
```json
{ "username": "cajero1", "password": "cajero123", "role": "CASHIER" }
```
| Field | Rules |
|---|---|
| username | required, 3–50 chars, only letters, digits, `.`, `_`, `-` |
| password | required, 8–72 chars |
| role | required, `ADMIN` or `CASHIER` |

`201`: user. Errors: `409 Username already exists: <username>`.

#### `PATCH /users/{id}`
All fields optional; only the ones sent change.
```json
{ "password": "nuevaClave1", "role": "ADMIN", "active": false }
```
| Field | Rules |
|---|---|
| password | 8–72 chars (resets the password) |
| role | `ADMIN` / `CASHIER` |
| active | boolean |

`200`: user. Errors: `404 User not found with id: <id>`, `400 You can't deactivate or demote your own user`.

### 6.3 Cash sessions

Session object:
```json
{
  "id": 1,
  "status": "OPEN",
  "openedAt": "2026-12-20T20:50:00.438Z",
  "closedAt": null,
  "openingCash": 500.00,
  "salesByPaymentMethod":    { "CASH": 160.00, "CARD": 25.00, "TRANSFER": 0 },
  "outcomesByPaymentMethod": { "CASH": 50.00,  "CARD": 0,     "TRANSFER": 20.00 },
  "expectedCash": 610.00,
  "countedCash": null,
  "difference": null,
  "notes": null,
  "openedBy": "admin",
  "closedBy": null
}
```
- `salesByPaymentMethod` / `outcomesByPaymentMethod` always contain all three keys.
- `expectedCash` is live while OPEN, frozen when CLOSED.
- `countedCash`, `difference`, `closedAt`, `closedBy`, `notes` are `null` until closed.
- `openedBy` / `closedBy` are usernames.

#### `GET /sessions/current` (CASHIER)
`200`: the open session. Errors: `400 No open cash session` (normal state when the register is closed; show "Caja cerrada", not an error screen).

#### `POST /sessions/open` (ADMIN)
```json
{ "openingCash": 500 }
```
`openingCash`: required, ≥ 0. `201`: session. Errors: `400 A cash session is already open, close it first`.

#### `POST /sessions/current/close` (ADMIN)
```json
{ "countedCash": 600, "notes": "Faltan 10" }
```
| Field | Rules |
|---|---|
| countedCash | required, ≥ 0 |
| notes | optional, ≤ 255 chars |

`200`: the closed session with `expectedCash`, `countedCash`, `difference`. Errors: `400 No open cash session`, `400 Session has pending orders, complete or cancel them before closing`.

#### `GET /sessions` (ADMIN)
`200`: all sessions, newest `openedAt` first.

#### `GET /sessions/{id}` (ADMIN)
`200`: session. Errors: `404 Cash session not found with id: <id>`.

### 6.4 Products

Product object (the entity itself):
```json
{ "id": 2, "name": "Agua de Horchata", "category": "REFRESCO", "price": 30.00, "stock": 18, "active": true, "stockProductId": null }
```
`stockProductId`: the product whose stock this one uses, or `null` when it has its own. When set, `stock` is already the shared stock.

#### `GET /products` (CASHIER)
`200`: **all** products, active and inactive, unsorted. Filter `active === true` for the order screen.

#### `GET /products/{id}` (CASHIER)
`200`: product. Errors: `404 Product not found with id: <id>`.

#### `POST /products` (ADMIN)
```json
{ "name": "Torta de Carnitas", "category": "TORTA", "price": 50, "stock": 10 }
```
| Field | Rules |
|---|---|
| name | required (not null) |
| category | required, enum Category |
| price | required, ≥ 0.01 |
| stock | optional, ≥ 0, default 0 (logged as RESTOCK `Initial stock` if > 0) |
| active | optional, default true |
| stockProductId | optional, an existing product that holds its own stock. Omit `stock` or send 0 when set. |
| id | ignored (the server always creates a new product) |

`201`: product. Errors: `404 Product not found with id: <id>` (unknown `stockProductId`), `400 A product that shares stock can't have its own initial stock`, `400 <name> already uses another product's stock`.

#### `PUT /products/{id}` (ADMIN)
Full update of `name`, `category`, `price` (all required, same rules as POST). `active` optional (send `true` to reactivate a deactivated product). `stock` is **ignored**; omit it or send the current value (if sent it must still be ≥ 0). `stockProductId` is **ignored** too: the link is set on create only.

`200`: product. Errors: `404 Product not found with id: <id>`. An `id` in the body is ignored; the path id decides.

#### `DELETE /products/{id}` (ADMIN)
Soft delete (`active = false`). Past orders keep referencing it. `200`: the deactivated product (`active: false`). Errors: `404 Product not found with id: <id>`. Calling it twice is harmless. Reactivate with `PUT /products/{id}` and `"active": true`.

### 6.5 Inventory

Stock movement object:
```json
{
  "id": 5, "productId": 1, "productName": "Torta de Carnitas",
  "delta": -2, "reason": "SALE", "note": null,
  "orderId": 1, "subOrderId": 1,
  "createdAt": "2026-12-20T20:50:00.645Z", "createdBy": "cajero1"
}
```
`orderId` / `subOrderId` are set for SALE and CANCEL, `null` otherwise.

#### `POST /products/{id}/stock-adjustments` (CASHIER)
```json
{ "delta": 5, "reason": "RESTOCK", "note": "Proveedor" }
```
| Field | Rules |
|---|---|
| delta | required, non-zero integer; RESTOCK > 0, WASTE < 0, ADJUSTMENT either |
| reason | required: `RESTOCK`, `WASTE` or `ADJUSTMENT` |
| note | optional, ≤ 255 chars |

`201`: movement. Errors: `404 Product not found with id: <id>`, `400 Delta cannot be zero`, `400 RESTOCK must add stock (positive delta)`, `400 WASTE must remove stock (negative delta)`, `400 SALE is recorded by orders, use RESTOCK, WASTE or ADJUSTMENT` (same for CANCEL), `400 Not enough stock for: <name>` (would go below 0).

#### `GET /products/{id}/stock-movements` (CASHIER)
`200`: movements of the product, newest first. Products that share stock return the same history. Errors: `404`.

#### `GET /products/low-stock?threshold=5` (CASHIER)
`threshold` optional, default 5, ≥ 0. `200`: **active** products that hold their own stock (`stockProductId` null) with `stock ≤ threshold`, lowest stock first (product objects). Errors: `400 Threshold cannot be negative`.

### 6.6 Orders

Order summary object (list and create responses):
```json
{ "orderId": 1, "totalAmount": 185.00, "status": "PENDING", "createdAt": "2026-12-20T20:50:00.645Z" }
```

Order detail object:
```json
{
  "orderId": 1,
  "totalAmount": 185.00,
  "status": "PENDING",
  "createdAt": "2026-12-20T20:50:00.645Z",
  "createdBy": "cajero1",
  "subOrders": [
    {
      "orderId": 1,
      "subOrderId": 1,
      "customerName": "Sara",
      "subtotalAmount": 160.00,
      "status": "COMPLETED",
      "paymentMethod": "CASH",
      "amountReceived": 200,
      "change": 40.00,
      "items": [
        { "productId": 1, "productName": "Torta de Carnitas", "quantity": 2, "unitPrice": 50.00, "totalPrice": 100.00, "notes": "bien ahogada" },
        { "productId": 2, "productName": "Agua de Horchata", "quantity": 2, "unitPrice": 30.00, "totalPrice": 60.00, "notes": null }
      ]
    }
  ]
}
```
The sub-order object (also returned by the sub-order endpoints) has `paymentMethod`, `amountReceived` and `change` = `null` until paid; `amountReceived` / `change` stay `null` for CARD and TRANSFER.

#### `POST /orders` (CASHIER) — needs an open session
```json
{
  "subOrders": [
    { "customerName": "Sara", "items": [ { "productId": 1, "quantity": 2, "notes": "bien ahogada" }, { "productId": 2, "quantity": 2 } ] },
    { "customerName": "Jose", "items": [ { "productId": 3, "quantity": 1 } ] }
  ]
}
```
| Field | Rules |
|---|---|
| subOrders | required, ≥ 1 |
| subOrders[].customerName | required, not blank |
| subOrders[].items | required, ≥ 1 |
| items[].productId | required, existing and active product |
| items[].quantity | required, ≥ 1 |
| items[].notes | optional, ≤ 255 chars |

The same product can appear in several sub-orders. `201`: order **summary** (call `GET /orders/{orderId}` for sub-order ids). Errors: `400 No open cash session`, `404 Product not found with id: <id>`, `400 Product not available: <name>`, `400 Not enough stock for: <name>`, `409` lock conflict (retry).

#### `GET /orders` (CASHIER)
Never returns the full history.

| Param | Rules |
|---|---|
| sessionId | optional, orders of that cash session |
| date | optional, `YYYY-MM-DD`, orders created that day (server time) |
| status | optional, `PENDING` / `COMPLETED` / `CANCELED` (case-insensitive) |

- No `sessionId` and no `date` → **today's** orders.
- `sessionId` and `date` together → `400 Use either 'sessionId' or 'date', not both`.
- Sorted newest first. `200`: array of order summaries.
- Errors: `404 Cash session not found with id: <id>`, `400 Invalid status: <value>`.
- Typical calls: register screen → `?sessionId={current.id}`; pending queue → `?sessionId={current.id}&status=PENDING`; history → `?date=2026-12-20`.
- A session that spans midnight is split across two dates; use `sessionId` for drawer reconciliation.

#### `GET /orders/{id}` (CASHIER)
`200`: order detail. Errors: `404 Order not found with id: <id>`.

#### `PATCH /orders/{id}/suborders/{subOrderId}/status` (CASHIER) — pay a sub-order, needs an open session
```json
{ "status": "COMPLETED", "paymentMethod": "CASH", "amountReceived": 200 }
```
| Field | Rules |
|---|---|
| status | required, must be `COMPLETED` (case-insensitive) |
| paymentMethod | required: `CASH`, `CARD`, `TRANSFER` |
| amountReceived | required for CASH, ≥ subtotal, > 0; ignored (stored as null) for CARD / TRANSFER |

`200`: sub-order with `change`. Errors: `400 Status can only be COMPLETED here, use the /cancel endpoint to cancel`, `404 Order not found...`, `404 Sub-order <s> not found in order <o>`, `400 Order is already <STATUS> and cannot be changed`, `400 Sub-order is already <STATUS> and cannot be changed`, `400 Payment method is required to complete a sub-order`, `400 Cash received must cover the subtotal of <amount>`, `400 No open cash session`.

#### `PATCH /orders/{id}/status?status=COMPLETED` (CASHIER) — close out the order
No body. `status` must be `COMPLETED`. `200`: order summary. Errors: `400 Status can only be COMPLETED here...`, `404`, `400 Order is already <STATUS> and cannot be changed`, `400 All sub-orders must be completed before completing the order`, `400 Order has no active sub-orders, cancel it instead`.

#### `POST /orders/{id}/suborders/{subOrderId}/cancel` (ADMIN)
No body. `200`: sub-order (`CANCELED`). Stock restored, order total lowered. Errors: `404`, `400 Order is already ...`, `400 Sub-order is already ...`.

#### `POST /orders/{id}/cancel` (ADMIN)
No body. `200`: order summary (`CANCELED`). Stock restored for every non-canceled sub-order. Errors: `404`, `400 Order is already ...`, `400 Order has paid sub-orders, cancel the pending sub-orders and complete the order instead`.

### 6.7 Money transactions

Transaction object:
```json
{
  "id": 3, "type": "OUT", "category": "SUPPLIES", "amount": 50,
  "paymentMethod": "CASH", "description": "Bolillos y chile",
  "createdAt": "2026-12-20T20:50:03.188Z", "subOrderId": null, "createdBy": "admin"
}
```
`subOrderId` is set for sales.

#### `GET /transactions` (CASHIER)
| Param | Rules |
|---|---|
| from | optional `YYYY-MM-DD`, default today |
| to | optional `YYYY-MM-DD`, default `from` (or today) |
| type | optional `IN` / `OUT` (case-insensitive) |

Range is inclusive of both days (server time). `200`: transactions, newest first. Errors: `400 'from' must be on or before 'to'`, `400 Invalid transaction type: <value>`.

#### `POST /transactions/outcomes` (ADMIN) — needs an open session
```json
{ "category": "SUPPLIES", "amount": 50, "paymentMethod": "CASH", "description": "Bolillos y chile" }
```
| Field | Rules |
|---|---|
| category | required: `SUPPLIES`, `WITHDRAWAL`, `OTHER` |
| amount | required, ≥ 0.01 |
| paymentMethod | optional, default `CASH` |
| description | required, not blank, ≤ 255 chars |

`201`: transaction (`type: OUT`). Errors: `400 SALE is not an outcome category, sales are recorded when a sub-order is completed`, `400 No open cash session`.

---

## 7. End-to-end flows

### 7.1 Start of day (ADMIN)
1. `POST /auth/login`
2. `GET /sessions/current` → 400 (closed) → `POST /sessions/open {openingCash}`
3. `GET /products/low-stock` → restock with `POST /products/{id}/stock-adjustments {delta, reason: RESTOCK}`

### 7.2 Take and charge an order (CASHIER)
1. `GET /products` (filter active) → build the cart per customer
2. `POST /orders` → `orderId`
3. `GET /orders/{orderId}` → sub-order ids and subtotals
4. For each customer: `PATCH /orders/{id}/suborders/{subId}/status {status: COMPLETED, paymentMethod, amountReceived?}` → show `change`
5. When all non-canceled sub-orders are COMPLETED: `PATCH /orders/{id}/status?status=COMPLETED`
6. Refresh `GET /sessions/current` and product stock

### 7.3 Customer leaves before paying (ADMIN)
- One customer: `POST /orders/{id}/suborders/{subId}/cancel`, then complete the order if the rest are paid.
- Nobody paid yet: `POST /orders/{id}/cancel`.

### 7.4 Expense during the shift (ADMIN)
`POST /transactions/outcomes {category, amount, paymentMethod?, description}` → `expectedCash` drops if CASH.

### 7.5 End of day (ADMIN)
1. `GET /orders?sessionId={current.id}&status=PENDING` → must be empty (complete or cancel each)
2. `GET /sessions/current` → show expected cash
3. Count the drawer → `POST /sessions/current/close {countedCash, notes?}` → show `difference`

### 7.6 Staff management (ADMIN)
`GET /users`, `POST /users`, `PATCH /users/{id}` (reset password, change role, deactivate).

---

## 8. Client implementation checklist

- [ ] One API client: base URL from config, bearer header, JSON, error parsing for all shapes in section 2.
- [ ] Global 401 handler (except on `/auth/login`): clear the token, go to login.
- [ ] Role-based UI: hide ADMIN actions for CASHIER (section 1.4). The server still enforces them.
- [ ] Handle "no open session" (`400 No open cash session`) as a normal state: block order creation, show who must open the register.
- [ ] After any mutation, refetch what it affects: payments/cancels → order detail, order list, current session, products; stock adjustments → product and movements; outcomes → current session and transactions.
- [ ] Show server-computed totals (`totalAmount`, `subtotalAmount`, `change`, `expectedCash`, `difference`); local math only for previews.
- [ ] Disable buttons while a request is in flight (avoid double orders / double payments). The API has no idempotency keys.
- [ ] Retry once on `409 Another order is updating the same products, please retry`.
- [ ] Format money as MXN and timestamps in local time.
- [ ] Use dates in `YYYY-MM-DD` for `date`, `from`, `to`.

## 9. Known limitations (as of this version)

- No reports endpoints (sales by product/day, best sellers): planned next. Build simple totals from `/transactions` and `/sessions` meanwhile.
- No token refresh, no logout endpoint, no self-service password change.
- `GET /products` has no filters or pagination and includes inactive products.
- No idempotency keys: a retried `POST /orders` after a network timeout can create a duplicate order. Check `GET /orders?sessionId=...` before retrying.
- No real-time updates (websockets); poll or refetch on focus.
- Product `name` is not unique and not checked for blank strings.
