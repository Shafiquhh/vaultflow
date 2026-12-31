# VaultFlow — Digital Wallet & Fund Transfer System

A full-stack **simulated digital wallet and peer-to-peer fund transfer system** built with **Java 17, Spring Boot 4.2, PostgreSQL, Flyway**, and a responsive **HTML/CSS/JavaScript** dashboard.

> **Disclaimer:** All accounts, balances, deposits, and transfers are **simulated demo data**. No real money, banking integration, or external payment gateways are connected.

---

## Features

- **Demo Accounts (Idempotent Seeding):** Starts with **Alice (₹10,000.00)**, **Bob (₹5,000.00)**, and **Charlie (₹2,500.00)**—restarting the app never duplicates users/wallets or resets existing balances.
- **View Balances:** Live PostgreSQL-backed wallet balances for each demo user.
- **Add Simulated Funds:** Credit funds to any wallet with optional notes and instant transaction logging.
- **Atomic Peer-to-Peer Transfers:** Debit sender, credit receiver, and record the transaction in a single `@Transactional` database boundary.
- **Financial Correctness & Concurrency Safety:**
  - `BigDecimal` only (`NUMERIC(19, 2)` in PostgreSQL), strictly capped at 2 decimal places.
  - Rejects `null`, zero, negative, same-wallet, nonexistent-wallet (`404`), and insufficient-balance (`409`) requests.
  - Pessimistic row-level locking (`SELECT ... FOR UPDATE`) with **ascending wallet-ID lock ordering** to prevent double-spending and deadlocks.
  - Optimistic locking (`@Version`) plus database `CHECK (balance >= 0)` and `CHECK (amount > 0)` constraints.
- **Transaction History:** Filter by scope (**This Wallet / All**) and type (**All / Transfers / Deposits**), showing sender, receiver, amount, description, type badge, and timestamp.
- **Responsive Fintech Dashboard:** Served directly from Spring Boot static resources (`/`), with transfer confirmation modal, quick-amount chips, loading skeletons, empty states, and toast feedback.
- **Production-Ready Packaging:** Flyway schema migrations (`V1` + `V2`), health check endpoints (`/api/health`, `/actuator/health`), multi-stage `Dockerfile`, and Render Blueprint (`render.yaml`).

---

## Architecture

```text
Browser (HTML/CSS/JS)
   │  REST / JSON
   ▼
Spring Boot Controllers  (UserController, WalletController, TransactionController, HealthController)
   │  DTOs + Bean Validation + GlobalExceptionHandler
   ▼
WalletService            (@Transactional, Pessimistic Locking, Deadlock-Safe Lock Ordering)
   │
   ▼
Spring Data JPA Repositories
   │  Flyway-managed schema (V1 + V2)
   ▼
PostgreSQL 18
```

---

## Database Schema

| Table | Purpose & Key Constraints |
|---|---|
| `wallet_users` | `id` (PK), `name` (`NOT NULL`), `email` (`NOT NULL`, `UNIQUE`), `created_at` (`NOT NULL`) |
| `wallets` | `id` (PK), `user_id` (`FK → wallet_users.id`, `UNIQUE`), `balance` (`NUMERIC(19,2)`, `CHECK >= 0`), `version` (`BIGINT`), `updated_at` (`NOT NULL`) |
| `wallet_transactions` | `id` (PK), `amount` (`NUMERIC(19,2)`, `CHECK > 0`), `type` (`CHECK IN ('ADD_FUNDS', 'TRANSFER')`), `sender_wallet_id` (`FK`, nullable for deposits), `receiver_wallet_id` (`FK`, `NOT NULL`), `description`, `created_at` |

---

## REST API Endpoints

| Method | Endpoint | Description | Success Status |
|---|---|---|---|
| `GET` | `/api/health` | Service health check | `200 OK` |
| `GET` | `/actuator/health` | Spring Boot Actuator health endpoint | `200 OK` |
| `GET` | `/api/users` | List demo users with wallet ID and balance | `200 OK` |
| `GET` | `/api/wallets/{id}/balance` | Get wallet details and balance | `200 OK` |
| `POST` | `/api/wallets/{id}/add-funds` | Add simulated demo funds | `201 Created` |
| `POST` | `/api/wallets/transfer` | Transfer funds atomically between wallets | `201 Created` |
| `GET` | `/api/wallets/{id}/transactions` | Wallet transaction history (newest first) | `200 OK` |
| `GET` | `/api/transactions` | All transactions across demo wallets | `200 OK` |
| `GET` | `/api/transactions/{id}` | Single transaction by ID | `200 OK` |

### Sample Requests

**Add Funds**
```bash
curl -X POST http://localhost:8080/api/wallets/1/add-funds \
  -H "Content-Type: application/json" \
  -d '{"amount": 500.00, "description": "Demo top-up"}'
```

**Transfer Money**
```bash
curl -X POST http://localhost:8080/api/wallets/transfer \
  -H "Content-Type: application/json" \
  -d '{"senderWalletId": 1, "receiverWalletId": 2, "amount": 350.50, "description": "Lunch split"}'
```

---

## Local Setup & Run

See [REQUIREMENTS.md](REQUIREMENTS.md) for prerequisites and environment variables.

1. **Create the PostgreSQL database:**
   ```sql
   CREATE DATABASE digital_wallet;
   ```
2. **Set environment variables** (do **not** commit real passwords):
   - **PowerShell (Windows):**
     ```powershell
     $env:DB_URL="jdbc:postgresql://localhost:5432/digital_wallet"
     $env:DB_USERNAME="postgres"
     $env:DB_PASSWORD="your_local_password"
     ```
   - **Bash (macOS/Linux):**
     ```bash
     export DB_URL="jdbc:postgresql://localhost:5432/digital_wallet"
     export DB_USERNAME="postgres"
     export DB_PASSWORD="your_local_password"
     ```
3. **Run the application:**
   - Windows: `.\mvnw.cmd spring-boot:run`
   - macOS/Linux: `./mvnw spring-boot:run`
4. Open `http://localhost:8080` in your browser.

---

## Running Tests

Runs unit tests (`WalletServiceUnitTest`) and real PostgreSQL integration tests (`DigitalWalletApplicationTests`, `WalletIntegrationTest`), including rollback, concurrent overdraw protection, and deadlock-free opposite-direction transfers:

```powershell
# Windows
.\mvnw.cmd -B clean verify
```

```bash
# macOS / Linux
./mvnw -B clean verify
```

---

## Deploy to Render (Blueprint)

This repository includes a multi-stage `Dockerfile` and `render.yaml` Blueprint for zero-touch deployment:

1. Push this repository to GitHub.
2. Log in to [Render](https://dashboard.render.com/).
3. Click **New → Blueprint** and select your GitHub repository.
4. Render will automatically:
   - Provision a free PostgreSQL database (`digital-wallet-db`).
   - Build the Spring Boot JAR inside Docker (`eclipse-temurin:17-jdk` → `eclipse-temurin:17-jre`).
   - Inject `DB_HOST`, `DB_PORT`, `DB_NAME`, `DB_USERNAME`, `DB_PASSWORD`, and `DB_SSLMODE=require`.
   - Run Flyway migrations (`V1` + `V2`) and validate the schema.
   - Seed Alice, Bob, and Charlie idempotently.
   - Monitor `/api/health`.

---

## Project Structure

```text
src/main/java/com/shafiq/digital_wallet/
├── config/         DemoDataInitializer
├── controller/     UserController, WalletController, TransactionController, HealthController
├── dto/            AddFundsRequest, TransferRequest, UserResponse, WalletResponse, TransactionResponse
├── entity/         User, Wallet, WalletTransaction
├── exception/      ErrorResponse, GlobalExceptionHandler, custom exceptions
├── repository/     UserRepository, WalletRepository, WalletTransactionRepository
└── service/        WalletService
src/main/resources/
├── db/migration/   V1__init_schema.sql, V2__add_constraints_and_columns.sql
└── static/         index.html, styles.css, app.js
```
