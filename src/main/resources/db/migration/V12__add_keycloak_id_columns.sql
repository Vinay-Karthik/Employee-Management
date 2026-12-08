ALTER TABLE admins ADD COLUMN keycloak_id VARCHAR(100) NULL;
ALTER TABLE admins ADD CONSTRAINT uk_admins_keycloak_id UNIQUE (keycloak_id);
ALTER TABLE admins DROP COLUMN password_hash;
ALTER TABLE admins DROP COLUMN token_version;

ALTER TABLE employees ADD COLUMN keycloak_id VARCHAR(100) NULL;
ALTER TABLE employees ADD CONSTRAINT uk_employees_keycloak_id UNIQUE (keycloak_id);
ALTER TABLE employees DROP COLUMN password_hash;
ALTER TABLE employees DROP COLUMN token_version;
