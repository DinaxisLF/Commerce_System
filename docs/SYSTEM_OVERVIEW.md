# Tortas Ahogadas POS: system overview and mobile app design

## 1. What the backend is for

A point of sale backend for a Tortas Ahogadas restaurant. It runs one counter where a cashier takes a table's order, splits it **per customer** (everyone pays separately), charges each customer with cash, card or transfer, and keeps the cash drawer, stock and expenses honest.

It answers the questions the owner cares about at the end of the day:

- How much should be in the drawer, and how much is actually there?
- What was sold, to whom, by which cashier, and how was it paid?
- What went out (supplies, withdrawals) and who registered it?
- How much stock is left, and why did it change?

Stack: Spring Boot 4.1 / Java 17, Postgres (Supabase), stateless JWT auth. All responses are JSON; business errors are `{ "status": 400, "message": "..." }` and field validation errors are a `{ field: message }` map. The full contract (DB model, every endpoint, request/response examples, error messages) is in [`API_REFERENCE.md`](API_REFERENCE.md).

## 2. Core concepts

| Concept | What it means |
|---|---|
| **User** | `ADMIN` (owner/manager) or `CASHIER`. Deactivating a user kills their token immediately. |
| **Cash session** | One drawer shift. Only **one** can be OPEN. Orders and outcomes need an open session. Opens with `openingCash`, closes with `countedCash`; the backend computes `expectedCash` and `difference`. |
| **Order** | A table/ticket. Holds one or more **sub-orders**. Total = sum of non-canceled sub-orders. |
| **Sub-order** | One customer's part of the order (`customerName` + items). Paid on its own when completed. |
| **Product** | Name, category (`TORTA`, `TACO`, `REFRESCO`), price, stock, active flag. Deleting = deactivating. |
| **Stock movement** | Every stock change, with reason (`SALE`, `CANCEL`, `RESTOCK`, `WASTE`, `ADJUSTMENT`), who did it and which order caused it. |
| **Money transaction** | `IN` (a sale, created automatically when a sub-order is paid) or `OUT` (outcome: `SUPPLIES`, `WITHDRAWAL`, `OTHER`). |

### Lifecycle rules the app must respect

- Statuses: `PENDING` → `COMPLETED` or `CANCELED`. Both are final.
- A sub-order is completed **by paying it**: `CASH` needs `amountReceived ≥ subtotal` (backend returns `change`); `CARD` / `TRANSFER` need no amount.
- An order can be completed only when every non-canceled sub-order is `COMPLETED`.
- Creating an order takes stock immediately (fails with 400 if not enough). Canceling gives it back.
- Only `CASH` affects the drawer: `expectedCash = openingCash + cash sales − cash outcomes`.
- A session can't close while any order in it is still `PENDING`.

## 3. API reference

All endpoints except login need `Authorization: Bearer <token>`. 401 = missing/expired/invalid token or deactivated user → send to login. 403 = role not allowed.

### Auth and users

| Method | Path | Role | Body / params | Returns |
|---|---|---|---|---|
| POST | `/auth/login` | public | `{username, password}` | `{token, username, role, expiresAt}` |
| GET | `/users` | ADMIN | | `[{id, username, role, active}]` |
| POST | `/users` | ADMIN | `{username, password (8–72), role}` | user (409 if username taken) |
| PATCH | `/users/{id}` | ADMIN | `{password?, role?, active?}` | user (an admin can't demote/deactivate themselves) |

### Cash sessions

| Method | Path | Role | Body / params | Returns |
|---|---|---|---|---|
| GET | `/sessions/current` | any | | session (400 "No open cash session" if none) |
| POST | `/sessions/open` | ADMIN | `{openingCash}` | session (400 if one is already open) |
| POST | `/sessions/current/close` | ADMIN | `{countedCash, notes?}` | closed session with `difference` |
| GET | `/sessions` | ADMIN | | all sessions, newest first |
| GET | `/sessions/{id}` | ADMIN | | one session |

Session object: `id, status, openedAt, closedAt, openingCash, salesByPaymentMethod {CASH, CARD, TRANSFER}, outcomesByPaymentMethod {...}, expectedCash, countedCash, difference, notes, openedBy, closedBy`.

### Products and inventory

| Method | Path | Role | Body / params | Returns |
|---|---|---|---|---|
| GET | `/products` | any | | all products, **including inactive** (filter `active` in the app) |
| GET | `/products/{id}` | any | | product |
| POST | `/products` | ADMIN | `{name, category, price, stock}` | product (initial stock logged as RESTOCK) |
| PUT | `/products/{id}` | ADMIN | `{name, category, price}` | product (stock is ignored here) |
| DELETE | `/products/{id}` | ADMIN | | deactivates the product |
| POST | `/products/{id}/stock-adjustments` | any | `{delta, reason, note?}` | movement. `RESTOCK` > 0, `WASTE` < 0, `ADJUSTMENT` either; `SALE`/`CANCEL` rejected; can't go below 0 |
| GET | `/products/{id}/stock-movements` | any | | movement history |
| GET | `/products/low-stock?threshold=5` | any | | products with stock ≤ threshold |

### Orders

| Method | Path | Role | Body / params | Returns |
|---|---|---|---|---|
| POST | `/orders` | any | `{subOrders: [{customerName, items: [{productId, quantity, notes?}]}]}` | `{orderId, totalAmount, status, createdAt}` |
| GET | `/orders?sessionId=&date=YYYY-MM-DD&status=` | any | all optional; `sessionId` **or** `date` (400 if both); no params = **today** | `[{orderId, totalAmount, status, createdAt}]`, newest first (404 if the session doesn't exist) |
| GET | `/orders/{id}` | any | | full detail: sub-orders, items, payments, `createdBy` |
| PATCH | `/orders/{id}/suborders/{subId}/status` | any | `{status:"COMPLETED", paymentMethod, amountReceived?}` | sub-order with `change` |
| PATCH | `/orders/{id}/status?status=COMPLETED` | any | | order (only `COMPLETED` allowed here) |
| POST | `/orders/{id}/suborders/{subId}/cancel` | ADMIN | | sub-order (stock restored, total lowered) |
| POST | `/orders/{id}/cancel` | ADMIN | | order (stock restored for all) |

### Transactions

| Method | Path | Role | Body / params | Returns |
|---|---|---|---|---|
| GET | `/transactions?from=YYYY-MM-DD&to=YYYY-MM-DD&type=IN\|OUT` | any | all optional (defaults to today) | `[{id, type, category, amount, paymentMethod, description, createdAt, subOrderId, createdBy}]` |
| POST | `/transactions/outcomes` | ADMIN | `{category: SUPPLIES\|WITHDRAWAL\|OTHER, amount, paymentMethod? (default CASH), description}` | transaction |

## 4. Mobile app (React Native): screens

### Navigation

```
Login
 └─ App (role-aware tabs)
     ├─ Caja        (session status / open / close)       all roles; actions ADMIN
     ├─ Órdenes     (list → detail → pay / cancel)        all roles
     ├─ + Nueva     (new order builder)                   all roles
     ├─ Inventario  (products, stock, movements)          all roles; edit ADMIN
     └─ Más         (movimientos de dinero, usuarios, historial de cajas, cerrar sesión)
```

Hide (don't just disable) what the role can't do. A CASHIER never sees: open/close session, cancel buttons, product create/edit/delete, register outcome, users, session history.

### 4.1 Login

- Username + password → `POST /auth/login`.
- Store `token`, `role`, `username`, `expiresAt` in **secure storage** (`expo-secure-store` / Keychain), never AsyncStorage.
- On app start, skip login if the token is still before `expiresAt`.
- Global HTTP interceptor: any 401 → clear storage, go to Login with "Sesión expirada". 403 → toast "No tienes permiso".

### 4.2 Caja (home screen)

Calls `GET /sessions/current` on focus and pull-to-refresh.

- **No open session (400):**
  - ADMIN: "Abrir caja" form with `openingCash` → `POST /sessions/open`.
  - CASHIER: blocking banner "Caja cerrada, pide al administrador que la abra". New order is disabled.
- **Open session:** big card with **Efectivo esperado** (`expectedCash`), then breakdown:
  - Apertura, ventas por método (`salesByPaymentMethod`), gastos por método (`outcomesByPaymentMethod`), abierta por / desde.
  - Shortcut: "Órdenes pendientes (N)" from `GET /orders?sessionId={current.id}&status=PENDING`.
  - ADMIN: **Cerrar caja** → modal with `countedCash` and `notes`; show the live difference (counted − expected) before confirming; then show the closed-session summary returned. If the backend says there are pending orders, link to them.

### 4.3 Nueva orden (order builder)

The most used screen; optimize for speed at the counter.

1. Product grid from `GET /products` (only `active`), grouped by category tabs TORTA / TACO / REFRESCO, showing price and stock; out-of-stock tiles disabled.
2. Customers as horizontal chips: "+ Cliente" adds a sub-order with a name. Tapping a product adds it to the selected customer.
3. Per item: quantity stepper and a notes field ("bien ahogada", "sin cebolla").
4. Bottom bar: subtotal per customer and order total (computed locally for preview; the backend total is the truth).
5. "Enviar" → `POST /orders` → go to the order detail. On 400 (stock, closed session) show the message and keep the cart.

### 4.4 Órdenes (list)

- Scope selector at the top: **Caja actual** (default, `GET /orders?sessionId={current.id}`) or **Por día** with a date picker (`GET /orders?date=YYYY-MM-DD`). If no session is open, default to today (`GET /orders`).
- Segmented filter: Todas / Pendientes / Completadas / Canceladas → add `&status=...`.
- Row: `#orderId`, total, status badge, time. Already sorted newest first.

### 4.5 Detalle de orden

`GET /orders/{id}`.

- Header: order #, status, total, created by, time.
- One card per sub-order: customer name, items (qty × name, unit price, notes), subtotal, status; if paid, method, received and change.
- Per PENDING sub-order: **Cobrar** → payment sheet (4.6).
- ADMIN only: "Cancelar" per pending sub-order and "Cancelar orden", each with a confirmation dialog (stock is returned).
- **Completar orden** appears when every non-canceled sub-order is COMPLETED → `PATCH /orders/{id}/status?status=COMPLETED`.

### 4.6 Cobrar (payment sheet)

- Method picker: Efectivo / Tarjeta / Transferencia.
- Efectivo: amount received with quick buttons (exact, 100, 200, 500); show change live; block confirm if below subtotal.
- Confirm → `PATCH /orders/{id}/suborders/{subId}/status` with `{status: "COMPLETED", paymentMethod, amountReceived}`. Show the returned `change` large.
- If it was the last pending sub-order, offer "Completar orden" right away.

### 4.7 Inventario

- List from `GET /products` with search and category filter; stock badge red when ≤ 5. Banner "N productos con poco stock" from `GET /products/low-stock`.
- **Detalle de producto:** data + movement history (`GET /products/{id}/stock-movements`): reason, ±delta, note, who, when, linked order (tap → order detail).
- **Ajustar stock** (all roles): reason Reabasto (+) / Merma (−) / Ajuste (±), quantity, note → `POST /products/{id}/stock-adjustments`.
- ADMIN: create product (with initial stock), edit name/category/price, deactivate. Inactive products shown greyed in a separate section.

### 4.8 Movimientos de dinero

- Date range picker (default today) and IN/OUT filter → `GET /transactions`.
- Totals at top: ingresos, egresos, neto, by payment method.
- Row: type icon, category, amount, method, description, who, time; sales link to their order.
- ADMIN: **Registrar gasto** → category (Insumos / Retiro / Otro), amount, method (default Efectivo), description → `POST /transactions/outcomes`. Needs an open session.

### 4.9 Historial de cajas (ADMIN)

- `GET /sessions`: date, opened/closed by, expected vs counted, difference colored (red if short, green if over).
- Detail `GET /sessions/{id}`: same breakdown as the Caja card, plus that session's orders from `GET /orders?sessionId={id}` (tap → order detail).

### 4.10 Usuarios (ADMIN)

- `GET /users` list with role and active switch.
- Create user (`POST /users`): username, password, role.
- Edit (`PATCH /users/{id}`): reset password, change role, activate/deactivate. Disable these controls on the admin's own row.

## 5. Implementation notes for the app

- **API client:** one module with base URL from config, auth header, and error parsing for every error shape listed in `API_REFERENCE.md` section 2 (show `message` as-is to the user).
- **Server state:** React Query (TanStack) fits well: invalidate `session/current`, `orders`, `products` after every payment, cancel, adjustment or outcome so totals and stock stay in sync.
- **Money:** amounts come as numbers with 2 decimals; format as MXN (`Intl.NumberFormat('es-MX', {style:'currency', currency:'MXN'})`). Never trust local math for anything persisted.
- **Dates:** timestamps are server time; display in local time.
- **CORS** doesn't apply to native apps; it only matters for a web build (`CORS_ORIGIN`).
- **Device on the LAN:** point the base URL to the server's LAN IP (not `localhost`) when testing on a phone.

## 6. Gaps worth knowing (backend)

- No **reports** endpoints yet (sales by day/product, best sellers). It is the next roadmap step; until then, the app can only build simple totals from `/transactions` and `/sessions`.
- `GET /products` has no `active` filter or pagination.
- No password change for the logged-in cashier (only ADMIN via `PATCH /users/{id}`).
- No token refresh: the user logs in again after `JWT_EXPIRATION_HOURS` (default 12).
