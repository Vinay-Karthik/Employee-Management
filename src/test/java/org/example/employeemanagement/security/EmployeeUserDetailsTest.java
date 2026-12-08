package org.example.employeemanagement.security;

import org.example.employeemanagement.entity.Admin;
import org.example.employeemanagement.entity.Employee;
import org.example.employeemanagement.entity.Role;
import org.example.employeemanagement.repository.AdminRepository;
import org.example.employeemanagement.repository.EmployeeRepository;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.InjectMocks;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.springframework.security.core.userdetails.UserDetails;
import org.springframework.security.core.userdetails.UsernameNotFoundException;

import java.util.Optional;

import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.Mockito.when;

@ExtendWith(MockitoExtension.class)
class EmployeeUserDetailsTest {

    @Mock
    private AdminRepository adminRepository;

    @Mock
    private EmployeeRepository employeeRepository;

    @InjectMocks
    private EmployeeUserDetailsService userDetailsService;

    @Test
    void wrapsAdminAndEmployeeAsUserDetailsPrincipal() {
        Admin admin = Admin.builder()
                .id(7L)
                .keycloakId("kc-alice-7")
                .username("alice")
                .name("Alice Admin")
                .email("alice@example.com")
                .role(Role.ROLE_ADMIN)
                .enabled(false)
                .build();

        EmployeeUserDetails adminDetails = new EmployeeUserDetails(admin);

        assertSame(admin, adminDetails.getAdmin());
        assertNull(adminDetails.getEmployee());
        assertTrue(adminDetails.isAdmin());
        assertEquals(7L, adminDetails.getId());
        assertEquals("kc-alice-7", adminDetails.getKeycloakId());
        assertEquals("alice", adminDetails.getUsername());
        assertNull(adminDetails.getPassword());
        assertEquals(Role.ROLE_ADMIN, adminDetails.getRole());
        assertFalse(adminDetails.isEnabled());
        assertTrue(adminDetails.isAccountNonExpired());
        assertTrue(adminDetails.isAccountNonLocked());
        assertTrue(adminDetails.isCredentialsNonExpired());
        assertEquals(1, adminDetails.getAuthorities().size());
        assertEquals("ROLE_ADMIN", adminDetails.getAuthorities().iterator().next().getAuthority());

        Employee employee = Employee.builder()
                .id(12L)
                .keycloakId("kc-bob-12")
                .username("bob")
                .role(Role.ROLE_EMPLOYEE)
                .enabled(true)
                .build();

        EmployeeUserDetails empDetails = new EmployeeUserDetails(employee);
        assertSame(employee, empDetails.getEmployee());
        assertNull(empDetails.getAdmin());
        assertFalse(empDetails.isAdmin());
        assertEquals("kc-bob-12", empDetails.getKeycloakId());
        assertEquals(Role.ROLE_EMPLOYEE, empDetails.getRole());
    }

    @Test
    void userDetailsServiceLoadsByKeycloakIdAndThrowsWhenMissing() {
        Admin admin = Admin.builder()
                .id(3L)
                .keycloakId("kc-superadmin")
                .username("superadmin")
                .role(Role.ROLE_ADMIN)
                .enabled(true)
                .build();

        Employee employee = Employee.builder()
                .id(12L)
                .keycloakId("kc-bob")
                .username("bob")
                .role(Role.ROLE_EMPLOYEE)
                .enabled(true)
                .build();

        when(adminRepository.findByKeycloakId("kc-superadmin")).thenReturn(Optional.of(admin));
        when(employeeRepository.findByKeycloakId("kc-bob")).thenReturn(Optional.of(employee));
        when(adminRepository.findByKeycloakId("kc-missing")).thenReturn(Optional.empty());
        when(employeeRepository.findByKeycloakId("kc-missing")).thenReturn(Optional.empty());

        UserDetails loadedAdmin = userDetailsService.loadEmployeeUserByKeycloakId("kc-superadmin", Role.ROLE_ADMIN);
        EmployeeUserDetails typedAdmin = assertInstanceOf(EmployeeUserDetails.class, loadedAdmin);
        assertEquals(3L, typedAdmin.getId());
        assertTrue(typedAdmin.isAdmin());

        UserDetails loadedEmployee = userDetailsService.loadEmployeeUserByKeycloakId("kc-bob", Role.ROLE_EMPLOYEE);
        EmployeeUserDetails typedEmp = assertInstanceOf(EmployeeUserDetails.class, loadedEmployee);
        assertEquals(12L, typedEmp.getId());
        assertFalse(typedEmp.isAdmin());
        assertEquals(Role.ROLE_EMPLOYEE, typedEmp.getRole());

        assertThrows(UsernameNotFoundException.class,
                () -> userDetailsService.loadEmployeeUserByKeycloakId("kc-missing"));
    }
}
