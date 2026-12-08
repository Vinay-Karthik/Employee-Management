# Test Commands for Employee Management API

Base URL: `http://localhost:9090/api`

> **Authentication required:** every endpoint except `GET /actuator/health` requires
> `Authorization: Bearer <accessToken>` issued by Keycloak (`KEYCLOAK_ISSUER_URI`,
> defaulting to `http://localhost:8080/realms/employee-management`).
>
> A default admin account (`username: admin`, `email: admin@example.com`, optional `keycloakId`
> via `KEYCLOAK_DEFAULT_ADMIN_ID`) is created on startup if no admin exists yet.

---

## 0. Authentication & Onboarding

### Obtain Access Token from Keycloak

```bash
TOKEN=$(curl -s -X POST http://localhost:8080/realms/employee-management/protocol/openid-connect/token \
  -H "Content-Type: application/x-www-form-urlencoded" \
  -d "grant_type=password" \
  -d "client_id=employee-management-api" \
  -d "username=admin" \
  -d "password=admin12345" \
  | jq -r '.access_token')
```

### Create Employee (`POST /employees`, `ROLE_ADMIN`)

Creates an employee account (with `ROLE_EMPLOYEE`). When `keycloakId` is omitted and `keycloak.admin.enabled=true`, the API creates the user in Keycloak via the `employee-management-admin` service account (`client_credentials`), assigns the `EMPLOYEE` realm role (and optional `password`), and stores the returned Keycloak `sub` as `keycloakId`:

```bash
curl -X POST http://localhost:9090/api/employees \
  -H "Authorization: Bearer $TOKEN" \
  -H "Content-Type: application/json" \
  -d '{
    "username": "john_doe",
    "password": "Password123!",
    "name": "John Doe",
    "email": "john.doe@example.com",
    "hireDate": "2026-01-15"
  }'
```

**Expected Response (`201 Created`):**

```json
{
  "employee_Id": 2,
  "keycloakId": "e6b2d4d8-1234-4abc-9def-0123456789ab",
  "username": "john_doe",
  "name": "John Doe",
  "email": "john.doe@example.com",
  "hireDate": "2026-01-15",
  "role": "ROLE_EMPLOYEE",
  "departmentId": null,
  "departmentName": null,
  "departmentCode": null
}
```

### Roles & Permissions

| Action | Required |
|---|---|
| `GET /actuator/health` | Public |
| `POST /admins/**`, `GET /admins/**`, `DELETE /admins/**` | `ROLE_ADMIN` |
| `POST /employees`, `PUT /employees/assign-department`, `PUT /employees/{id}`, `PATCH /employees/{id}/status`, `DELETE /employees/{id}` | `ROLE_ADMIN` |
| `GET /departments/**` | Any authenticated user |
| `GET /employees/**`, `GET /attendance/**` | `ROLE_ADMIN` for all records; `ROLE_EMPLOYEE` only for own employee ID (`403` otherwise) |
| `POST /attendance/check-in`, `POST /attendance/check-out` | `ROLE_ADMIN` for any employee; `ROLE_EMPLOYEE` only for own employee ID (`403` otherwise) |
| `POST /departments/**`, `PUT /departments/**`, `DELETE /departments/**` | `ROLE_ADMIN` |
| `DELETE /attendance/{id}` | `ROLE_ADMIN` |

---

## 1. Departments

```bash
curl -X POST http://localhost:9090/api/departments \
  -H "Authorization: Bearer $TOKEN" \
  -H "Content-Type: application/json" \
  -d '{"name": "Engineering", "code": "ENG"}'
```

---

## 2. Assign Department Using Employee ID (ADMIN)

Assign a department using only `employeeId` and `departmentId`:

```bash
curl -X PUT http://localhost:9090/api/employees/assign-department \
  -H "Authorization: Bearer $TOKEN" \
  -H "Content-Type: application/json" \
  -d '{
    "employeeId": 2,
    "departmentId": 1
  }'
```

---

## 3. Attendance Check-In & Check-Out

### Check-In (before `09:00` = `PRESENT`, after `09:00` = `LATE`)

```bash
curl -X POST http://localhost:9090/api/attendance/check-in \
  -H "Authorization: Bearer $TOKEN" \
  -H "Content-Type: application/json" \
  -d '{
    "employeeId": 2,
    "date": "2026-11-30",
    "checkIn": "08:55:00"
  }'
```

### Check-Out

```bash
curl -X POST http://localhost:9090/api/attendance/check-out \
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
curl "http://localhost:9090/api/employees?page=0&size=10&sort=name,asc" \
  -H "Authorization: Bearer $TOKEN"

curl "http://localhost:9090/api/attendance/employee/2?page=0&size=10&sort=date,desc" \
  -H "Authorization: Bearer $TOKEN"
```

---

## Notes

- All endpoints are prefixed with `/api` (`server.servlet.context-path` in `application.yml`)
- Date format: `YYYY-MM-DD`; Time format: `HH:MM:SS` (24-hour)
- Maximum page size is capped at `100` (`spring.data.web.pageable.max-page-size`)
- Rate limit: defaults to `5` requests/minute locally (`RATE_LIMIT_CAPACITY`)
- Production requires `DB_URL`, `DB_USERNAME`, `DB_PASSWORD`, and `KEYCLOAK_ISSUER_URI` (plus `KEYCLOAK_ADMIN_ENABLED=true`, `KEYCLOAK_SERVER_URL`, `KEYCLOAK_ADMIN_CLIENT_ID`, and `KEYCLOAK_ADMIN_CLIENT_SECRET` if Keycloak provisioning is enabled)
