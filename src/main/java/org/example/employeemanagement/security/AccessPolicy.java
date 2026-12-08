package org.example.employeemanagement.security;

import org.example.employeemanagement.entity.Role;
import org.springframework.security.access.AccessDeniedException;
import org.springframework.stereotype.Component;

/**
 * Centralizes resource ownership and role-based authorization checks across services.
 */
@Component
public class AccessPolicy {

    public void requireAdminOrSelf(Long targetEmployeeId, EmployeeUserDetails currentUser, String deniedMessage) {
        if (!canAccessEmployee(targetEmployeeId, currentUser)) {
            throw new AccessDeniedException(deniedMessage);
        }
    }

    public void requireAdmin(EmployeeUserDetails currentUser, String deniedMessage) {
        if (currentUser == null || !currentUser.isAdmin()) {
            throw new AccessDeniedException(deniedMessage);
        }
    }

    public boolean canAccessEmployee(Long targetEmployeeId, EmployeeUserDetails currentUser) {
        if (currentUser == null) {
            return false;
        }
        return currentUser.getRole() == Role.ROLE_ADMIN || targetEmployeeId.equals(currentUser.getId());
    }
}
