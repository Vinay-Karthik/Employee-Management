package org.example.employeemanagement.security;

import org.example.employeemanagement.entity.Admin;
import org.example.employeemanagement.entity.Employee;
import org.example.employeemanagement.entity.Role;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.InjectMocks;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.springframework.security.authentication.AbstractAuthenticationToken;
import org.springframework.security.authentication.DisabledException;
import org.springframework.security.core.userdetails.UsernameNotFoundException;
import org.springframework.security.oauth2.jwt.Jwt;
import org.springframework.security.oauth2.server.resource.InvalidBearerTokenException;

import java.time.Instant;
import java.util.List;
import java.util.Map;

import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.Mockito.when;

@ExtendWith(MockitoExtension.class)
class KeycloakJwtAuthenticationConverterTest {

    @Mock
    private EmployeeUserDetailsService userDetailsService;

    @InjectMocks
    private KeycloakJwtAuthenticationConverter converter;

    @Test
    void convertsAdminJwtIntoEmployeeUserDetailsAuthentication() {
        Admin admin = Admin.builder()
                .id(1L)
                .keycloakId("kc-admin-1")
                .username("admin")
                .name("Admin")
                .email("admin@example.com")
                .role(Role.ROLE_ADMIN)
                .enabled(true)
                .build();
        when(userDetailsService.loadEmployeeUserByKeycloakId("kc-admin-1", Role.ROLE_ADMIN))
                .thenReturn(new EmployeeUserDetails(admin));

        Jwt jwt = jwt("kc-admin-1", List.of("ADMIN"));
        AbstractAuthenticationToken auth = converter.convert(jwt);

        assertNotNull(auth);
        EmployeeUserDetails principal = assertInstanceOf(EmployeeUserDetails.class, auth.getPrincipal());
        assertEquals(1L, principal.getId());
        assertEquals("kc-admin-1", principal.getKeycloakId());
        assertEquals("admin", auth.getName());
        assertTrue(auth.getAuthorities().stream().anyMatch(a -> "ROLE_ADMIN".equals(a.getAuthority())));
    }

    @Test
    void convertsEmployeeJwtWithRolePrefix() {
        Employee employee = Employee.builder()
                .id(10L)
                .keycloakId("kc-emp-10")
                .username("alice")
                .name("Alice")
                .email("alice@example.com")
                .role(Role.ROLE_EMPLOYEE)
                .enabled(true)
                .build();
        when(userDetailsService.loadEmployeeUserByKeycloakId("kc-emp-10", Role.ROLE_EMPLOYEE))
                .thenReturn(new EmployeeUserDetails(employee));

        Jwt jwt = jwt("kc-emp-10", List.of("ROLE_EMPLOYEE"));
        AbstractAuthenticationToken auth = converter.convert(jwt);

        assertNotNull(auth);
        EmployeeUserDetails principal = assertInstanceOf(EmployeeUserDetails.class, auth.getPrincipal());
        assertEquals(10L, principal.getId());
        assertFalse(principal.isAdmin());
        assertTrue(auth.getAuthorities().stream().anyMatch(a -> "ROLE_EMPLOYEE".equals(a.getAuthority())));
    }

    @Test
    void rejectsMissingSubjectUnknownUserDisabledUserAndRoleMismatch() {
        Jwt noSub = Jwt.withTokenValue("tok")
                .header("alg", "RS256")
                .claim("realm_access", Map.of("roles", List.of("ADMIN")))
                .issuedAt(Instant.now())
                .expiresAt(Instant.now().plusSeconds(60))
                .build();
        assertThrows(InvalidBearerTokenException.class, () -> converter.convert(noSub));

        when(userDetailsService.loadEmployeeUserByKeycloakId("kc-missing", Role.ROLE_EMPLOYEE))
                .thenThrow(new UsernameNotFoundException("Not found"));
        assertThrows(InvalidBearerTokenException.class,
                () -> converter.convert(jwt("kc-missing", List.of("EMPLOYEE"))));

        Employee disabled = Employee.builder()
                .id(5L)
                .keycloakId("kc-disabled")
                .username("disabled")
                .role(Role.ROLE_EMPLOYEE)
                .enabled(false)
                .build();
        when(userDetailsService.loadEmployeeUserByKeycloakId("kc-disabled", Role.ROLE_EMPLOYEE))
                .thenReturn(new EmployeeUserDetails(disabled));
        assertThrows(DisabledException.class,
                () -> converter.convert(jwt("kc-disabled", List.of("EMPLOYEE"))));

        Employee employee = Employee.builder()
                .id(6L)
                .keycloakId("kc-mismatch")
                .username("mismatch")
                .role(Role.ROLE_EMPLOYEE)
                .enabled(true)
                .build();
        when(userDetailsService.loadEmployeeUserByKeycloakId("kc-mismatch", Role.ROLE_ADMIN))
                .thenReturn(new EmployeeUserDetails(employee));
        assertThrows(InvalidBearerTokenException.class,
                () -> converter.convert(jwt("kc-mismatch", List.of("ADMIN"))));
    }

    private Jwt jwt(String subject, List<String> roles) {
        return Jwt.withTokenValue("tok")
                .header("alg", "RS256")
                .subject(subject)
                .claim("realm_access", Map.of("roles", roles))
                .issuedAt(Instant.now())
                .expiresAt(Instant.now().plusSeconds(60))
                .build();
    }
}
