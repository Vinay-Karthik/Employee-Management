# Test Commands for Employee Management API

Base URL: `http://localhost:8080/api`

> **Authentication required:** every endpoint except the two public auth endpoints
> (`POST /auth/register`, `POST /auth/login`) needs
> `Authorization: Bearer <accessToken>`. Examples below assume you exported the token as `$TOKEN`.

---

## 0. Authentication

### Register (creates a ROLE_EMPLOYEE account)

```bash
curl -X POST http://localhost:8080/api/auth/register \
  -H "Content-Type: application/json" \
  -d '{
    "username": "alice",
    "email": "alice@example.com",
    "password": "password123"
  }'
```

**Expected Response (201 Created):**

```json
{
  "accessToken": "eyJhbGciOiJIUzI1NiJ9...",
  "tokenType": "Bearer",
  "expiresIn": 900,
  "username": "alice",
  "role": "ROLE_EMPLOYEE"
}
```

### Login

```bash
curl -X POST http://localhost:8080/api/auth/login \
  -H "Content-Type: application/json" \
  -d '{"username": "alice", "password": "password123"}'
```

**Expected Response (200 OK):** same shape as the register response.

Capture the token for the examples below:

```bash
TOKEN=$(curl -s -X POST http://localhost:8080/api/auth/login \
  -H "Content-Type: application/json" \
  -d '{"username": "alice", "password": "password123"}' \
  | jq -r '.accessToken')
```

### Use the access token

```bash
curl http://localhost:8080/api/employees \
  -H "Authorization: Bearer $TOKEN"
```

Missing, malformed or expired tokens return **401 Unauthorized** with the standard `ErrorResponse` body.

Access tokens live for 15 minutes. Once one expires, log in again to obtain a new token.
Logout is client-side: discard the stored token.

### Current user

```bash
curl http://localhost:8080/api/auth/me \
  -H "Authorization: Bearer $TOKEN"
```

### Roles

| Action | Required |
|---|---|
| `GET /employees`, `/departments`, `/attendance` | any authenticated user |
| `POST /attendance/check-in`, `/attendance/check-out` | any authenticated user |
| `POST` / `PUT` / `DELETE` on `/employees`, `/departments` | `ROLE_ADMIN` |
| `DELETE /attendance/{id}` | `ROLE_ADMIN` |

Public registration always creates `ROLE_EMPLOYEE`. To promote an account in MySQL:

```sql
UPDATE users SET role = 'ROLE_ADMIN' WHERE username = 'alice';
```

Insufficient privileges return **403 Forbidden**.

---

## 1. Create Department


```bash
curl -X POST http://localhost:8080/api/departments \
  -H "Content-Type: application/json" \
  -d '{
    "name": "Engineering",
    "code": "ENG"
  }'
```

**Expected Response (201 Created):**
```json
{
  "id": 1,
  "name": "Engineering",
  "code": "ENG"
}
```

---

## 2. Create Employee (requires department)

```bash
curl -X POST http://localhost:8080/api/employees \
  -H "Content-Type: application/json" \
  -d '{
    "name": "John Doe",
    "email": "john.doe@example.com",
    "hireDate": "2026-01-15",
    "departmentId": 1
  }'
```

**Expected Response (201 Created):**
```json
{
  "id": 1,
  "name": "John Doe",
  "email": "john.doe@example.com",
  "hireDate": "2026-01-15",
  "departmentId": 1,
  "departmentName": "Engineering",
  "departmentCode": "ENG"
}
```

---

## 3. Check-In (before 9:00 = PRESENT)

```bash
curl -X POST http://localhost:8080/api/attendance/check-in \
  -H "Content-Type: application/json" \
  -d '{
    "employeeId": 1,
    "date": "2026-11-25",
    "checkIn": "08:55"
  }'
```

**Expected Response (201 Created):**
```json
{
  "id": 1,
  "employeeId": 1,
  "date": "2026-11-25",
  "checkIn": "08:55:00",
  "checkOut": null,
  "employeeName": "John Doe",
  "employeeEmail": "john.doe@example.com"
}
```
Status will be **PRESENT** (check-in before 09:00).

---

## 4. Check-Out

```bash
curl -X POST http://localhost:8080/api/attendance/check-out \
  -H "Content-Type: application/json" \
  -d '{
    "employeeId": 1,
    "date": "2026-11-25",
    "checkOut": "17:30"
  }'
```

**Expected Response (200 OK):**
```json
{
  "id": 1,
  "employeeId": 1,
  "date": "2026-11-25",
  "checkIn": "08:55:00",
  "checkOut": "17:30:00",
  "employeeName": "John Doe",
  "employeeEmail": "john.doe@example.com"
}
```

---

## 5. Validation Error (400 Bad Request)

### Missing required fields
```bash
curl -X POST http://localhost:8080/api/employees \
  -H "Content-Type: application/json" \
  -d '{
    "name": "",
    "email": "invalid-email",
    "hireDate": null,
    "departmentId": null
  }'
```

**Expected Response (400):**
```json
{
  "timestamp": "2026-11-25T10:30:00",
  "status": 400,
  "error": "Validation Failed",
  "message": "Invalid request payload",
  "path": "/api/employees",
  "validationErrors": {
    "name": "Employee name is required",
    "email": "Email should be valid",
    "hireDate": "Hire date is required",
    "departmentId": "Department ID is required"
  }
}
```

### Duplicate email
```bash
curl -X POST http://localhost:8080/api/employees \
  -H "Content-Type: application/json" \
  -d '{
    "name": "Jane Doe",
    "email": "john.doe@example.com",
    "hireDate": "2026-02-01",
    "departmentId": 1
  }'
```

**Expected Response (409 Conflict):**
```json
{
  "timestamp": "2026-11-25T10:31:00",
  "status": 409,
  "error": "Conflict",
  "message": "A record with this value already exists",
  "path": "/api/employees"
}
```

---

## 6. Not Found Error (404)

### Get non-existent employee
```bash
curl -X GET http://localhost:8080/api/employees/999
```

**Expected Response (404):**
```json
{
  "timestamp": "2026-11-25T10:32:00",
  "status": 404,
  "error": "Not Found",
  "message": "Employee not found with id : '999'",
  "path": "/api/employees/999"
}
```

### Check-in for non-existent employee
```bash
curl -X POST http://localhost:8080/api/attendance/check-in \
  -H "Content-Type: application/json" \
  -d '{
    "employeeId": 999,
    "date": "2026-11-25",
    "checkIn": "08:55"
  }'
```

**Expected Response (404):**
```json
{
  "timestamp": "2026-11-25T10:33:00",
  "status": 404,
  "error": "Not Found",
  "message": "Employee not found with id : '999'",
  "path": "/api/attendance/check-in"
}
```

---

## Bonus: Query with Pagination

```bash
# Get all employees, page 0, size 5, sorted by name
curl "http://localhost:8080/api/employees?page=0&size=5&sort=name,asc"

# Get attendance for employee 1, page 0, size 10
curl "http://localhost:8080/api/attendance/employee/1?page=0&size=10"

# Get attendance for date range
curl "http://localhost:8080/api/attendance/date-range?startDate=2026-11-01&endDate=2026-11-30"

# Search departments
curl "http://localhost:8080/api/departments/search?name=Eng"
```

---

## Quick Test Sequence

Run these in order:

```bash
# 0. Register a user (public registration creates ROLE_EMPLOYEE)
curl -X POST http://localhost:8080/api/auth/register \
  -H "Content-Type: application/json" \
  -d '{"username": "admin", "email": "admin@example.com", "password": "password123"}'

# 0b. Promote that user to administrator (MySQL), then log in
mysql -u root -p attendance_db -e "UPDATE users SET role = 'ROLE_ADMIN' WHERE username = 'admin';"

# 1. Log in and capture the access token
TOKEN=$(curl -s -X POST http://localhost:8080/api/auth/login \
  -H "Content-Type: application/json" \
  -d '{"username": "admin", "password": "password123"}' | jq -r '.accessToken')

# 2. Create department (admin only)
curl -X POST http://localhost:8080/api/departments \
  -H "Authorization: Bearer $TOKEN" \
  -H "Content-Type: application/json" \
  -d '{"name": "Engineering", "code": "ENG"}'

# 3. Create employee (admin only)
curl -X POST http://localhost:8080/api/employees \
  -H "Authorization: Bearer $TOKEN" \
  -H "Content-Type: application/json" \
  -d '{"name": "John Doe", "email": "john@example.com", "hireDate": "2026-01-15", "departmentId": 1}'

# 4. Check in (PRESENT - before 9 AM)
curl -X POST http://localhost:8080/api/attendance/check-in \
  -H "Authorization: Bearer $TOKEN" \
  -H "Content-Type: application/json" \
  -d '{"employeeId": 1, "date": "2026-11-25", "checkIn": "08:55"}'

# 5. Check out
curl -X POST http://localhost:8080/api/attendance/check-out \
  -H "Authorization: Bearer $TOKEN" \
  -H "Content-Type: application/json" \
  -d '{"employeeId": 1, "date": "2026-11-25", "checkOut": "17:30"}'

# 6. Try duplicate email (409)
curl -X POST http://localhost:8080/api/employees \
  -H "Authorization: Bearer $TOKEN" \
  -H "Content-Type: application/json" \
  -d '{"name": "Jane", "email": "john@example.com", "hireDate": "2026-02-01", "departmentId": 1}'

# 7. Try invalid data (400)
curl -X POST http://localhost:8080/api/employees \
  -H "Authorization: Bearer $TOKEN" \
  -H "Content-Type: application/json" \
  -d '{"name": "", "email": "bad", "hireDate": null, "departmentId": null}'

# 8. Try non-existent ID (404)
curl http://localhost:8080/api/employees/999 \
  -H "Authorization: Bearer $TOKEN"
```

---

## Production schema

`application-prod.yml` uses `ddl-auto: validate`, so the auth table is **not** created
automatically. Apply this once against MySQL:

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
```

---

## Notes

- All endpoints are prefixed with `/api` (configured in `application.yml`)
- Date format: `YYYY-MM-DD` (ISO 8601)
- Time format: `HH:MM` or `HH:MM:SS` (24-hour)
- Pagination params: `page` (0-based), `size`, `sort` (e.g., `sort=name,asc`)
- Run with `./mvnw spring-boot:run --spring.profiles.active=local`
- JWT settings live under `security.jwt` in `application.yml`:
  - `JWT_SECRET` – Base64-encoded HS256 key, at least 32 bytes decoded (**required** in prod)
  - `JWT_ACCESS_EXPIRATION_MS` – default `900000` (15 minutes)
  - `JWT_ISSUER` – default `employee-management`
- Generate a production secret with:
  ```bash
  openssl rand -base64 48
  ```
