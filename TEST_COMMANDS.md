# Test Commands for Employee Management API

Base URL: `http://localhost:8080/api`

> **Authentication required:** every endpoint except `POST /auth/register`,
> `POST /auth/login`, `POST /auth/register-admin` (bootstrap only when zero admins exist),
> and `GET /actuator/health` requires `Authorization: Bearer <accessToken>`.

---

## 0. Authentication

### Bootstrap Admin (when no admin exists yet)

```bash
curl -X POST http://localhost:8080/api/auth/register-admin \
  -H "Content-Type: application/json" \
  -d '{
    "username": "admin",
    "email": "admin@example.com",
    "password": "adminpass123"
  }'
```

> Once at least one `ROLE_ADMIN` exists, `POST /auth/register-admin` requires an existing
> `ROLE_ADMIN` Bearer token (`401` if unauthenticated, `403` for `ROLE_EMPLOYEE`).

### Register Employee (creates `ROLE_EMPLOYEE` + linked `Employee`)

```bash
curl -X POST http://localhost:8080/api/auth/register \
  -H "Content-Type: application/json" \
  -d '{
    "username": "alice",
    "email": "alice@example.com",
    "password": "password123"
  }'
```

**Expected Response (`201 Created`):**

```json
{
  "id": 2,
  "username": "alice",
  "email": "alice@example.com",
  "role": "ROLE_EMPLOYEE",
  "employeeId": 2
}
```

### Login

```bash
curl -X POST http://localhost:8080/api/auth/login \
  -H "Content-Type: application/json" \
  -d '{"username": "admin", "password": "adminpass123"}'
```

**Expected Response (`200 OK`):**

```json
{
  "accessToken": "eyJhbGciOiJIUzI1NiJ9...",
  "tokenType": "Bearer",
  "expiresIn": 900,
  "username": "admin",
  "role": "ROLE_ADMIN",
  "employeeId": 1
}
```

Capture the token for subsequent requests:

```bash
TOKEN=$(curl -s -X POST http://localhost:8080/api/auth/login \
  -H "Content-Type: application/json" \
  -d '{"username": "admin", "password": "adminpass123"}' \
  | jq -r '.accessToken')
```

### Roles & Permissions

| Action | Required |
|---|---|
| `POST /auth/register`, `POST /auth/login` | Public |
| `POST /auth/register-admin` | Public for first admin, `ROLE_ADMIN` afterward |
| `GET /departments/**`, `GET /employees/**` | Any authenticated user |
| `POST /departments/**`, `PUT /departments/**`, `DELETE /departments/**` | `ROLE_ADMIN` |
| `POST /employees/**`, `PUT /employees/**`, `DELETE /employees/**` | `ROLE_ADMIN` |
| `POST /attendance/check-in`, `/attendance/check-out` | Own employee (`ROLE_EMPLOYEE`) or any employee (`ROLE_ADMIN`) |
| `GET /attendance`, `GET /attendance/employee/{id}`, `GET /attendance/{id}` | Own records (`ROLE_EMPLOYEE`) or all records (`ROLE_ADMIN`) |
| `DELETE /attendance/{id}` | `ROLE_ADMIN` |

---

## 1. Departments

```bash
curl -X POST http://localhost:8080/api/departments \
  -H "Authorization: Bearer $TOKEN" \
  -H "Content-Type: application/json" \
  -d '{"name": "Engineering", "code": "ENG"}'
```

---

## 2. Assign Employee to Department (or Create Employee)

If the user registered via `/auth/register`, assign their existing employee record to a department without creating a duplicate:

```bash
curl -X POST http://localhost:8080/api/employees \
  -H "Authorization: Bearer $TOKEN" \
  -H "Content-Type: application/json" \
  -d '{
    "id": 2,
    "departmentId": 1
  }'
```

Or create a new standalone employee directly:

```bash
curl -X POST http://localhost:8080/api/employees \
  -H "Authorization: Bearer $TOKEN" \
  -H "Content-Type: application/json" \
  -d '{
    "name": "John Doe",
    "email": "john.doe@example.com",
    "hireDate": "2026-01-15",
    "departmentId": 1
  }'
```

---

## 3. Attendance Check-In & Check-Out

### Check-In (before `09:00` = `PRESENT`, after `09:00` = `LATE`)

```bash
curl -X POST http://localhost:8080/api/attendance/check-in \
  -H "Authorization: Bearer $TOKEN" \
  -H "Content-Type: application/json" \
  -d '{
    "employeeId": 2,
    "date": "2026-11-30",
    "checkIn": "08:55:00"
  }'
```

*(Linked employees can omit `employeeId` to check in for themselves.)*

### Check-Out

```bash
curl -X POST http://localhost:8080/api/attendance/check-out \
  -H "Authorization: Bearer $TOKEN" \
  -H "Content-Type: application/json" \
  -d '{
    "employeeId": 2,
    "date": "2026-11-30",
    "checkOut": "17:30:00"
  }'
```

---

## 4. Pagination

```bash
curl "http://localhost:8080/api/employees?page=0&size=10&sort=name,asc" \
  -H "Authorization: Bearer $TOKEN"

curl "http://localhost:8080/api/attendance/employee/2?page=0&size=10&sort=date,desc" \
  -H "Authorization: Bearer $TOKEN"
```

---

## Production Schema (`ddl-auto: validate`)

`application-prod.yml` uses `ddl-auto: validate`. Apply this DDL once against MySQL:

```sql
CREATE TABLE IF NOT EXISTS users (
    id            BIGINT       NOT NULL AUTO_INCREMENT,
    username      VARCHAR(50)  NOT NULL,
    email         VARCHAR(150) NOT NULL,
    password_hash VARCHAR(100) NOT NULL,
    role          VARCHAR(20)  NOT NULL,
    enabled       BIT(1)       NOT NULL DEFAULT b'1',
    created_at    DATETIME(6)  NOT NULL,
    PRIMARY KEY (id),
    CONSTRAINT uk_users_username UNIQUE (username),
    CONSTRAINT uk_users_email UNIQUE (email)
) ENGINE=InnoDB;

CREATE TABLE IF NOT EXISTS departments (
    id   BIGINT       NOT NULL AUTO_INCREMENT,
    name VARCHAR(100) NOT NULL,
    code VARCHAR(10)  NOT NULL,
    PRIMARY KEY (id),
    CONSTRAINT uk_departments_name UNIQUE (name),
    CONSTRAINT uk_departments_code UNIQUE (code)
) ENGINE=InnoDB;

CREATE TABLE IF NOT EXISTS employees (
    id            BIGINT       NOT NULL AUTO_INCREMENT,
    name          VARCHAR(100) NOT NULL,
    email         VARCHAR(150) NOT NULL,
    hire_date     DATE         NOT NULL,
    department_id BIGINT       NOT NULL,
    user_id       BIGINT       NULL,
    PRIMARY KEY (id),
    CONSTRAINT uk_employees_email UNIQUE (email),
    CONSTRAINT uk_employees_user_id UNIQUE (user_id),
    CONSTRAINT fk_employees_department FOREIGN KEY (department_id) REFERENCES departments (id),
    CONSTRAINT fk_employees_user FOREIGN KEY (user_id) REFERENCES users (id)
) ENGINE=InnoDB;

CREATE TABLE IF NOT EXISTS attendances (
    id              BIGINT      NOT NULL AUTO_INCREMENT,
    employee_id     BIGINT      NOT NULL,
    attendance_date DATE        NOT NULL,
    check_in        TIME        NULL,
    check_out       TIME        NULL,
    status          VARCHAR(20) NOT NULL,
    PRIMARY KEY (id),
    CONSTRAINT uk_attendance_employee_date UNIQUE (employee_id, attendance_date),
    CONSTRAINT fk_attendances_employee FOREIGN KEY (employee_id) REFERENCES employees (id)
) ENGINE=InnoDB;
```

---

## Notes

- All endpoints are prefixed with `/api` (`server.servlet.context-path` in `application.yml`)
- Date format: `YYYY-MM-DD`; Time format: `HH:MM:SS` (24-hour)
- Maximum page size is capped at `100` (`spring.data.web.pageable.max-page-size`)
- Production requires `DB_URL`, `DB_USERNAME`, `DB_PASSWORD`, and `JWT_SECRET` (Base64-encoded HS256 key, ≥ 32 bytes decoded)
- Generate a production JWT secret with `openssl rand -base64 48`
