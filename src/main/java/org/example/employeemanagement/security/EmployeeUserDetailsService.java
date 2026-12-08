package org.example.employeemanagement.security;

import lombok.RequiredArgsConstructor;
import org.example.employeemanagement.entity.Role;
import org.example.employeemanagement.entity.SystemUser;
import org.example.employeemanagement.repository.AdminRepository;
import org.example.employeemanagement.repository.EmployeeRepository;
import org.springframework.security.core.userdetails.UserDetails;
import org.springframework.security.core.userdetails.UserDetailsService;
import org.springframework.security.core.userdetails.UsernameNotFoundException;
import org.springframework.stereotype.Service;

import java.util.Optional;
import java.util.function.Supplier;

@Service
@RequiredArgsConstructor
public class EmployeeUserDetailsService implements UserDetailsService {

    private final AdminRepository adminRepository;
    private final EmployeeRepository employeeRepository;

    @Override
    public UserDetails loadUserByUsername(String username) throws UsernameNotFoundException {
        return loadEmployeeUserByUsername(username);
    }

    public EmployeeUserDetails loadEmployeeUserByUsername(String username) throws UsernameNotFoundException {
        return resolveUser(
                () -> adminRepository.findByUsername(username).map(SystemUser.class::cast),
                () -> employeeRepository.findByUsername(username).map(SystemUser.class::cast),
                "User not found: " + username);
    }

    public EmployeeUserDetails loadEmployeeUserByKeycloakId(String keycloakId) throws UsernameNotFoundException {
        return resolveUser(
                () -> adminRepository.findByKeycloakId(keycloakId).map(SystemUser.class::cast),
                () -> employeeRepository.findByKeycloakId(keycloakId).map(SystemUser.class::cast),
                "User not found for Keycloak ID: " + keycloakId);
    }

    public EmployeeUserDetails loadEmployeeUserByKeycloakId(String keycloakId, Role expectedRole)
            throws UsernameNotFoundException {
        if (expectedRole == Role.ROLE_ADMIN) {
            return adminRepository.findByKeycloakId(keycloakId)
                    .map(EmployeeUserDetails::new)
                    .orElseThrow(() -> new UsernameNotFoundException("Admin not found for Keycloak ID: " + keycloakId));
        }
        if (expectedRole == Role.ROLE_EMPLOYEE) {
            return employeeRepository.findByKeycloakId(keycloakId)
                    .map(EmployeeUserDetails::new)
                    .orElseThrow(() -> new UsernameNotFoundException("Employee not found for Keycloak ID: " + keycloakId));
        }
        return loadEmployeeUserByKeycloakId(keycloakId);
    }

    private EmployeeUserDetails resolveUser(
            Supplier<Optional<SystemUser>> primaryLookup,
            Supplier<Optional<SystemUser>> secondaryLookup,
            String notFoundMessage) {
        return primaryLookup.get()
                .or(secondaryLookup)
                .map(EmployeeUserDetails::from)
                .orElseThrow(() -> new UsernameNotFoundException(notFoundMessage));
    }
}
