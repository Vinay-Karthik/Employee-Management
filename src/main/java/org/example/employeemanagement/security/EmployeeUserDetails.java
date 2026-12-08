package org.example.employeemanagement.security;

import lombok.Getter;
import org.example.employeemanagement.entity.Admin;
import org.example.employeemanagement.entity.Employee;
import org.example.employeemanagement.entity.Role;
import org.example.employeemanagement.entity.SystemUser;
import org.springframework.security.core.GrantedAuthority;
import org.springframework.security.core.authority.SimpleGrantedAuthority;
import org.springframework.security.core.userdetails.UserDetails;

import java.util.Collection;
import java.util.List;
import java.util.Objects;

/**
 * Adapter exposing {@link SystemUser} ({@link Admin} or {@link Employee}) as Spring Security {@link UserDetails}.
 */
@Getter
public class EmployeeUserDetails implements UserDetails {

    private final Long id;
    private final String keycloakId;
    private final String username;
    private final String name;
    private final String email;
    private final Role role;
    private final boolean enabled;
    private final Employee employee;
    private final Admin admin;

    public EmployeeUserDetails(Employee employee) {
        this(Objects.requireNonNull(employee, "Employee must not be null"), employee, null);
    }

    public EmployeeUserDetails(Admin admin) {
        this(Objects.requireNonNull(admin, "Admin must not be null"), null, admin);
    }

    private EmployeeUserDetails(SystemUser user, Employee employee, Admin admin) {
        this.id = user.getId();
        this.keycloakId = user.getKeycloakId();
        this.username = user.getUsername();
        this.name = user.getName();
        this.email = user.getEmail();
        this.role = user.getRole();
        this.enabled = user.isEnabled();
        this.employee = employee;
        this.admin = admin;
    }

    public static EmployeeUserDetails from(SystemUser user) {
        Objects.requireNonNull(user, "User must not be null");
        if (user instanceof Admin admin) {
            return new EmployeeUserDetails(admin);
        }
        if (user instanceof Employee employee) {
            return new EmployeeUserDetails(employee);
        }
        return new EmployeeUserDetails(user, null, null);
    }

    public boolean isAdmin() {
        return role == Role.ROLE_ADMIN;
    }

    @Override
    public Collection<? extends GrantedAuthority> getAuthorities() {
        return List.of(new SimpleGrantedAuthority(role.name()));
    }

    @Override
    public String getPassword() {
        return null;
    }

    @Override
    public String getUsername() {
        return username;
    }

    @Override
    public boolean isAccountNonExpired() {
        return true;
    }

    @Override
    public boolean isAccountNonLocked() {
        return true;
    }

    @Override
    public boolean isCredentialsNonExpired() {
        return true;
    }

    @Override
    public boolean isEnabled() {
        return enabled;
    }
}
