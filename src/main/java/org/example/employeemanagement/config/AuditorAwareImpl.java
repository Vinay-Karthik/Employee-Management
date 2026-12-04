package org.example.employeemanagement.config;

import org.example.employeemanagement.security.EmployeeUserDetails;
import org.springframework.data.domain.AuditorAware;
import org.springframework.security.core.Authentication;
import org.springframework.security.core.context.SecurityContextHolder;

import java.util.Optional;

public class AuditorAwareImpl implements AuditorAware<String> {

    public static final String SYSTEM_AUDITOR = "SYSTEM";

    @Override
    public Optional<String> getCurrentAuditor() {
        Authentication authentication = SecurityContextHolder.getContext().getAuthentication();

        Object principal = authentication.getPrincipal();
        if (principal instanceof EmployeeUserDetails userDetails && userDetails.getUsername() != null) {
            return Optional.of(userDetails.getUsername());
        }
        return Optional.of(SYSTEM_AUDITOR);
    }
}
