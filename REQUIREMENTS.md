# Requirements — Digital Wallet & Fund Transfer System

## 1. Runtime & Build Prerequisites

| Requirement | Version | Purpose |
|---|---|---|
| Java (JDK) | 17 | Compile and run Spring Boot application |
| Apache Maven | 3.9+ (bundled via Maven Wrapper `mvnw` / `mvnw.cmd`) | Build, test, and package JAR |
| PostgreSQL | 14+ (verified on PostgreSQL 18.7) | Primary relational database |
| Docker *(optional locally, used on Render)* | Latest | Containerized build & deployment |
| Modern Web Browser | Chrome / Edge / Firefox / Safari | Dashboard UI |

---

## 2. Backend Dependencies (`pom.xml`)

Managed by `spring-boot-starter-parent` **4.2.1**:

- `spring-boot-starter-webmvc` — REST APIs and static frontend serving
- `spring-boot-starter-data-jpa` — Hibernate ORM and Spring Data repositories
- `spring-boot-starter-validation` — Jakarta Bean Validation
- `spring-boot-starter-actuator` — `/actuator/health` and `/actuator/info`
- `spring-boot-starter-flyway` & `flyway-database-postgresql` — Versioned PostgreSQL migrations
- `org.postgresql:postgresql` (runtime) — PostgreSQL JDBC driver
- Test starters: `spring-boot-starter-data-jpa-test`, `spring-boot-starter-validation-test`, `spring-boot-starter-webmvc-test`

---

## 3. Environment Variables

No secrets or database passwords are hardcoded in the repository.

| Variable | Required | Default | Description |
|---|---|---|---|
| `DB_URL` | No (if `DB_HOST`/`DB_PORT`/`DB_NAME` are set in `prod`) | `jdbc:postgresql://localhost:5432/digital_wallet` | Full JDBC PostgreSQL URL |
| `DB_USERNAME` | Yes | `postgres` | Database username |
| `DB_PASSWORD` | Yes | *(empty)* | Database password |
| `DB_HOST` | In `prod` (via Render) | `localhost` | Database hostname (auto-injected by `render.yaml`) |
| `DB_PORT` | In `prod` (via Render) | `5432` | Database port (auto-injected by `render.yaml`) |
| `DB_NAME` | In `prod` (via Render) | `digital_wallet` | Database name (auto-injected by `render.yaml`) |
| `DB_SSLMODE` | In `prod` (via Render) | `require` | PostgreSQL SSL mode |
| `PORT` | No | `8080` | HTTP server port |
| `SPRING_PROFILES_ACTIVE` | No | *(default)* | Set to `prod` in Docker / Render |
| `SEED_DEMO_DATA` | No | `true` | Enable/disable idempotent demo seeding |
| `JPA_DDL_AUTO` | No | `validate` | Hibernate schema strategy |
| `DB_POOL_MAX_SIZE` | No (`prod`) | `10` | HikariCP max pool size |
| `DB_POOL_MIN_IDLE` | No (`prod`) | `2` | HikariCP min idle connections |

See [.env.example](.env.example) for a local template.

---

## 4. Functional Requirements

1. List seeded demo users (`Alice`, `Bob`, `Charlie`) with their wallet IDs and balances.
2. Retrieve an individual wallet's live balance and metadata.
3. Add simulated funds to a wallet with optional description.
4. Transfer funds atomically between two different wallets with confirmation modal.
5. View transaction history per wallet and across all wallets, filterable by type (`TRANSFER` / `ADD_FUNDS`).
6. Display clear, meaningful success and error feedback in the UI and consistent JSON error responses from the API.

---

## 5. Non-Functional & Financial Integrity Requirements

- **Precision:** `BigDecimal` only; stored as `NUMERIC(19, 2)`; max 2 decimal places enforced.
- **Validation:** Reject `null`, zero, negative amounts, same-wallet transfers, and invalid wallet IDs.
- **Atomicity:** Debit, credit, and transaction insert execute in a single `@Transactional` block and roll back entirely on failure.
- **Concurrency:** Pessimistic row locks (`SELECT ... FOR UPDATE`) acquired in ascending wallet-ID order, reinforced by `@Version` optimistic locking and DB `CHECK` constraints.
- **Idempotency:** Demo data seeding checks existence before creating users/wallets and never resets existing balances.
- **Security:** Environment-based credentials, `server.error.include-stacktrace=never`, non-root runtime user inside Docker, SSL enabled in production PostgreSQL connections.
- **Testing:** PostgreSQL integration tests (not H2-only) verifying validation, rollback, concurrent overdraw prevention, and deadlock safety.
