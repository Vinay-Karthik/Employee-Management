package org.example.employeemanagement.security;

import org.example.employeemanagement.entity.Employee;
import org.example.employeemanagement.entity.Role;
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
    private EmployeeRepository employeeRepository;

    @InjectMocks
    private EmployeeUserDetailsService userDetailsService;

    @Test
    void wrapsEmployeeAsUserDetailsPrincipal() {
        Employee employee = Employee.builder()
                .id(7L)
                .username("alice")
                .password("encoded-pass")
                .role(Role.ROLE_ADMIN)
                .enabled(false)
                .build();

        EmployeeUserDetails details = new EmployeeUserDetails(employee);

        assertSame(employee, details.getEmployee());
        assertEquals(7L, details.getId());
        assertEquals("alice", details.getUsername());
        assertEquals("encoded-pass", details.getPassword());
        assertEquals(Role.ROLE_ADMIN, details.getRole());
        assertFalse(details.isEnabled());
        assertTrue(details.isAccountNonExpired());
        assertTrue(details.isAccountNonLocked());
        assertTrue(details.isCredentialsNonExpired());
        assertEquals(1, details.getAuthorities().size());
        assertEquals("ROLE_ADMIN", details.getAuthorities().iterator().next().getAuthority());
    }

    @Test
    void userDetailsServiceLoadsEmployeeAndThrowsWhenMissing() {
        Employee employee = Employee.builder()
                .id(12L)
                .username("bob")
                .password("pw")
                .role(Role.ROLE_EMPLOYEE)
                .enabled(true)
                .build();

        when(employeeRepository.findByUsername("bob")).thenReturn(Optional.of(employee));
        when(employeeRepository.findByUsername("missing")).thenReturn(Optional.empty());

        UserDetails loaded = userDetailsService.loadUserByUsername("bob");
        EmployeeUserDetails typed = assertInstanceOf(EmployeeUserDetails.class, loaded);
        assertEquals(12L, typed.getId());
        assertEquals(Role.ROLE_EMPLOYEE, typed.getRole());
        assertTrue(typed.isEnabled());

        assertThrows(UsernameNotFoundException.class,
                () -> userDetailsService.loadUserByUsername("missing"));
    }
}
