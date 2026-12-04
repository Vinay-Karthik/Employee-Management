package org.example.employeemanagement;

import org.example.employeemanagement.config.AuditorAwareImpl;
import org.example.employeemanagement.entity.Admin;
import org.example.employeemanagement.entity.Employee;
import org.example.employeemanagement.entity.Role;
import org.example.employeemanagement.security.EmployeeUserDetails;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.Test;
import org.springframework.security.authentication.AnonymousAuthenticationToken;
import org.springframework.security.authentication.UsernamePasswordAuthenticationToken;
import org.springframework.security.core.authority.AuthorityUtils;
import org.springframework.security.core.context.SecurityContextHolder;

import java.time.LocalDate;

import static org.junit.jupiter.api.Assertions.assertEquals;

class AuditorAwareImplTest {

    private final AuditorAwareImpl auditorAware = new AuditorAwareImpl();

    @AfterEach
    void clearSecurityContext() {
        SecurityContextHolder.clearContext();
    }

    @Test
    void returnsSystemWhenAuthenticationIsNull() {
        SecurityContextHolder.clearContext();
        assertEquals(AuditorAwareImpl.SYSTEM_AUDITOR, auditorAware.getCurrentAuditor().orElseThrow());
    }

    @Test
    void returnsSystemWhenAuthenticationIsAnonymous() {
        AnonymousAuthenticationToken anonymous = new AnonymousAuthenticationToken(
                "key", "anonymousUser", AuthorityUtils.createAuthorityList("ROLE_ANONYMOUS"));
        SecurityContextHolder.getContext().setAuthentication(anonymous);

        assertEquals(AuditorAwareImpl.SYSTEM_AUDITOR, auditorAware.getCurrentAuditor().orElseThrow());
    }

    @Test
    void returnsAdminUsernameWhenAdminPrincipalIsAuthenticated() {
        Admin admin = Admin.builder()
                .id(1L)
                .username("admin_user")
                .name("Admin User")
                .email("admin@example.com")
                .password("encoded")
                .role(Role.ROLE_ADMIN)
                .enabled(true)
                .build();
        EmployeeUserDetails principal = new EmployeeUserDetails(admin);
        UsernamePasswordAuthenticationToken auth = new UsernamePasswordAuthenticationToken(
                principal, null, principal.getAuthorities());
        SecurityContextHolder.getContext().setAuthentication(auth);

        assertEquals("admin_user", auditorAware.getCurrentAuditor().orElseThrow());
    }

    @Test
    void returnsEmployeeUsernameWhenEmployeePrincipalIsAuthenticated() {
        Employee employee = Employee.builder()
                .id(2L)
                .username("alice")
                .name("Alice")
                .email("alice@example.com")
                .password("encoded")
                .role(Role.ROLE_EMPLOYEE)
                .hireDate(LocalDate.of(2025, 1, 1))
                .enabled(true)
                .build();
        EmployeeUserDetails principal = new EmployeeUserDetails(employee);
        UsernamePasswordAuthenticationToken auth = new UsernamePasswordAuthenticationToken(
                principal, null, principal.getAuthorities());
        SecurityContextHolder.getContext().setAuthentication(auth);

        assertEquals("alice", auditorAware.getCurrentAuditor().orElseThrow());
    }
}
