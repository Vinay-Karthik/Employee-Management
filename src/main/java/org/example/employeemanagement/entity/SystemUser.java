package org.example.employeemanagement.entity;

/**
 * Common identity contract for domain user accounts ({@link Admin} and {@link Employee})
 * adapted into Spring Security principals via {@code EmployeeUserDetails}.
 */
public interface SystemUser {

    Long getId();

    String getKeycloakId();

    String getUsername();

    String getName();

    String getEmail();

    Role getRole();

    boolean isEnabled();
}
