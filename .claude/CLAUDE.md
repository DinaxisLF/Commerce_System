# CLAUDE.md

This file provides guidance to Claude Code (claude.ai/code) when working with code in this repository.

## What this is

Spring Boot 4.1 / Java 17 REST API (Maven, Lombok, JPA, Bean Validation) for a Tortas Ahogadas restaurant point of sale: orders made of per-customer sub-orders, products/inventory, money transactions and cash sessions. JWT auth with ADMIN/CASHIER roles.

## Commands

Use the Maven wrapper (`./mvnw` in Git Bash, `.\mvnw.cmd` in PowerShell).

- Build: `./mvnw compile`
- Run: `./mvnw spring-boot:run` (needs a database, see Config)
- Unit tests: `./mvnw test -Dtest='*ServiceTest,*SecurityTest'` (service tests plus the `@WebMvcTest` endpoint role rules)
- Single test: `./mvnw test -Dtest=OrderServiceTest#cancelingSubOrderRestoresStockAndLowersTotal`
- `./mvnw test` with no filter also runs `TtBackendApplicationTests.contextLoads`, which needs a live database, `DB_PASSWORD` and `JWT_SECRET`. Use the filter above when no DB is available.

There is no linter or formatter configured.

## Config

The database is Postgres on Supabase (project `Tortas_DB`), used only as a database: no Supabase Auth or Data API. Tables live in the private `pos` schema, never in `public`, because Supabase's public API roles get full access to tables created there. `src/main/resources/application.properties` imports an optional, gitignored `.env` file at the repo root, so it is only found when the app runs from the root. It reads `DB_URL` (required, `jdbc:postgresql://...:5432/postgres?sslmode=require`; use the direct connection or the session pooler, not the transaction pooler on 6543), `DB_USERNAME` (default `postgres`) and `DB_PASSWORD` (required) from that file or from real env vars, plus the auth settings: `JWT_SECRET` (required, at least 32 characters), `ADMIN_USERNAME`/`ADMIN_PASSWORD` (required only while the users table is empty, to create the first admin), `JWT_EXPIRATION_HOURS` (default 12) and `CORS_ORIGIN` (default `http://localhost:5173`, comma-separated for several). Never commit credentials. Schema is managed by `spring.jpa.hibernate.ddl-auto=update`. It adds columns but never changes column types or adds non-null FKs to existing rows. Enum columns have a CHECK constraint that it doesn't update either: after adding an enum value, drop the old `<table>_<column>_check`. Postgres doesn't index foreign keys by itself, so declare an `@Index` for any FK you query by. DB data is disposable test data, so the usual fix is dropping and recreating tables.

## Architecture

Layered: `controller` → `service` → `repository` (Spring Data JPA), with `model` entities and `model/dto` request/response DTOs. Controllers stay thin, and business rules live in services.

- **Errors:** services throw `HttpClientErrorException(status, message)`. `exception/GlobalExceptionHandler` turns it into `{status, message}` JSON and also formats `@Valid` failures. Missing records throw 404 rather than returning null.
- **Order aggregate:** `Order` → `SubOrder` (one per customer, has its own status) → `SubOrderItems` (product, quantity, price snapshot, notes). Cascades go from `Order`, so save via `orderRepository.save(order)`. Back-references use `@ToString.Exclude`/`@EqualsAndHashCode.Exclude` to avoid Lombok `@Data` recursion.
- **Status rules (in `OrderService`):** order and sub-order statuses only move out of `PENDING`, and `COMPLETED`/`CANCELED` are final.
  - An order completes only when every non-canceled sub-order is `COMPLETED`, and at least one is.
  - Canceling a sub-order restores its stock and subtracts its subtotal from the order total.
  - Canceling an order restores stock for every sub-order not already canceled.
- **Stock:** only `InventoryService.change` modifies it: an atomic conditional UPDATE (no overselling) plus a `StockMovement` log row. Orders log SALE/CANCEL; manual changes go through `POST /products/{id}/stock-adjustments`. A product with `stockProductId` (set on create only) shares that product's stock: `getStock()` returns the shared stock and `InventoryService.change` updates the product that holds it. Products are soft-deleted (`active=false`) because sold items reference them.
- **Money:** `BigDecimal` with `@Column(precision = 10, scale = 2)`. Enums are stored with `@Enumerated(EnumType.STRING)`.
- **Auth (`security/`):** stateless JWT (HS256, Spring's Nimbus encoder/decoder, no third-party JWT lib). `POST /auth/login` is the only public endpoint. `SecurityConfig` reloads the `AppUser` from the DB on every request (deactivation and role changes apply immediately) and puts it as the principal. Role rules are `@PreAuthorize("hasRole('ADMIN')")` on controller methods. Services read the user with `CurrentUser.get()` to fill the audit fields (`createdBy`, `openedBy`, `closedBy`). 401/403 bodies use the same `{status, message}` shape.
- **Tests:** Mockito unit tests of services (`@ExtendWith(MockitoExtension.class)`, `@InjectMocks`), with entities built in memory. See `src/test/.../service/OrderServiceTest.java`. Services that read `CurrentUser` need `TestAuth.loginAs(...)` in `@BeforeEach` and `TestAuth.logout()` in `@AfterEach`. HTTP role rules live in `security/EndpointSecurityTest` (`@WebMvcTest` + `@WithMockUser`).

## Roadmap and workflow

Development workflow for every change:

1. Create a new branch from an up-to-date `main` (`feature/*` or `fix/*`).
2. Make the changes.
3. Add or update service tests for the new rules.
4. Run the tests (`./mvnw test -Dtest='*ServiceTest,*SecurityTest'`).
5. If they pass, add an entry at the top of `SCRATCHPAD.md` with what changed, any API, DB or Postman impact, and the test count. Then it's done. The user commits, pushes and merges.

Work is incremental: one branch per step, merged to `main` before the next. Planned order: payments (per sub-order, at completion) → transactions (outcomes) → cash-session (single open register, expected cash) → inventory (stock movement log) → auth (JWT, roles ADMIN/CASHIER) → reports. Don't pull a later step's features into the current branch.

Permissions (enforced since feature/auth; new endpoints must get the matching `@PreAuthorize`): ADMIN only opens or closes sessions, cancels orders and sub-orders, registers outcomes, manages products, prices and users, and sees reports. CASHIER creates and completes orders, adjusts inventory and sees the expected cash.

<!-- CODEGRAPH_START -->
## CodeGraph

In repositories indexed by CodeGraph (a `.codegraph/` directory exists at the repo root), reach for it BEFORE grep/find or reading files when you need to understand or locate code:

- **MCP tool** (when available): `codegraph_explore` answers most code questions in one call — the relevant symbols' verbatim source plus the call paths between them, including dynamic-dispatch hops grep can't follow. Name a file or symbol in the query to read its current line-numbered source. If it's listed but deferred, load it by name via tool search.
- **Shell** (always works): `codegraph explore "<symbol names or question>"` prints the same output.

If there is no `.codegraph/` directory, skip CodeGraph entirely — indexing is the user's decision.
<!-- CODEGRAPH_END -->
