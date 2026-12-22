# Apirat Shop

Multi-vendor marketplace portfolio monorepo (Shopee-like, simulated money) built with **Java 21**, **Spring Boot 4.2.1**, **Spring Cloud Gateway 2026.0.1**, **Keycloak 26.8.4**, **Apache Kafka 3.9.2 (KRaft)**, **PostgreSQL 18**, **Spring `JdbcClient` + Flyway**, **ArchUnit**, and **Angular 22 SSR + Tailwind CSS v4**.

See [HANDOFF.md](HANDOFF.md) for the full domain specification and [progress.md](progress.md) for phase-by-phase multi-agent progress and next tasks.

## Quick Start (Windows PowerShell)

### 1. Start Infrastructure (PostgreSQL, Kafka KRaft, Keycloak)
```powershell
docker compose up -d
```

- **PostgreSQL 18**: `localhost:5440` (5 isolated service DBs + `keycloak_db` via `docker/postgres/init-multi-db.sh`)
- **Kafka 3.9.2 (KRaft)**: `localhost:9094` (internal Docker network: `kafka:29092`)
- **Keycloak 26.8.4**: `http://localhost:8180` (realm `apirat-shop` auto-imported from `docker/keycloak/realm-export.json`). The realm is imported only into an empty database, so later changes to that file do not reach an existing volume.

Seeded Keycloak test accounts:
- `customer1` / `Customer123!` (`CUSTOMER`)
- `seller1` / `Seller123!` (`CUSTOMER`, `SELLER`); has no shop until they apply at `/sell` and `admin1` approves
- `admin1` / `Admin123!` (`CUSTOMER`, `ADMIN`)

### 2. Verify All Backend Modules (JUnit 5 + Testcontainers + ArchUnit)
```powershell
.\mvnw.cmd -B verify
```

### 3. Run a Backend Service Locally (with `-Xmx512m` heap cap)
```powershell
$env:JAVA_TOOL_OPTIONS="-Xmx512m"
.\mvnw.cmd spring-boot:run -pl services/user-service
.\mvnw.cmd spring-boot:run -pl services/catalog-service
.\mvnw.cmd spring-boot:run -pl services/inventory-service
.\mvnw.cmd spring-boot:run -pl services/order-service
.\mvnw.cmd spring-boot:run -pl services/mock-payment-service
.\mvnw.cmd spring-boot:run -pl services/api-gateway -Dspring-boot.run.profiles=local
```

### 4. Verify & Run Frontend (Angular 22 SSR + Tailwind v4 + Vitest)
```powershell
Set-Location .\frontend
npm.cmd test -- --watch=false
npm.cmd run build
npm.cmd start
```

### 5. Optional: Run Full Stack in Docker Compose
```powershell
docker compose --profile app up -d --build
```
