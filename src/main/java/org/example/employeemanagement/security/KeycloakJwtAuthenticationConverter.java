package org.example.employeemanagement.security;

import lombok.RequiredArgsConstructor;
import org.example.employeemanagement.entity.Role;
import org.springframework.core.convert.converter.Converter;
import org.springframework.security.authentication.AbstractAuthenticationToken;
import org.springframework.security.authentication.DisabledException;
import org.springframework.security.authentication.UsernamePasswordAuthenticationToken;
import org.springframework.security.core.GrantedAuthority;
import org.springframework.security.core.authority.SimpleGrantedAuthority;
import org.springframework.security.core.userdetails.UsernameNotFoundException;
import org.springframework.security.oauth2.jwt.Jwt;
import org.springframework.security.oauth2.server.resource.InvalidBearerTokenException;
import org.springframework.stereotype.Component;

import java.util.Collection;
import java.util.LinkedHashSet;
import java.util.Map;
import java.util.Set;

/**
 * Maps a validated Keycloak JWT into an Authentication whose principal is {@link EmployeeUserDetails}.
 */
@Component
@RequiredArgsConstructor
public class KeycloakJwtAuthenticationConverter implements Converter<Jwt, AbstractAuthenticationToken> {

    private final EmployeeUserDetailsService userDetailsService;

    @Override
    public AbstractAuthenticationToken convert(Jwt jwt) {
        String keycloakId = jwt.getSubject();
        if (keycloakId == null || keycloakId.isBlank()) {
            throw new InvalidBearerTokenException("Access token is missing subject (keycloakId)");
        }

        Set<Role> tokenRoles = extractKeycloakRoles(jwt);
        EmployeeUserDetails user = loadUser(keycloakId, tokenRoles);

        if (!user.isEnabled()) {
            throw new DisabledException("User account is disabled");
        }

        if (!tokenRoles.isEmpty() && !tokenRoles.contains(user.getRole())) {
            throw new InvalidBearerTokenException("Token role does not match registered user role");
        }

        Collection<GrantedAuthority> authorities = Set.of(new SimpleGrantedAuthority(user.getRole().name()));
        return new UsernamePasswordAuthenticationToken(user, jwt, authorities);
    }

    private EmployeeUserDetails loadUser(String keycloakId, Set<Role> tokenRoles) {
        try {
            if (tokenRoles.size() == 1) {
                return userDetailsService.loadEmployeeUserByKeycloakId(keycloakId, tokenRoles.iterator().next());
            }
            return userDetailsService.loadEmployeeUserByKeycloakId(keycloakId);
        } catch (UsernameNotFoundException ex) {
            throw new InvalidBearerTokenException("No user registered for Keycloak ID: " + keycloakId, ex);
        }
    }

    private Set<Role> extractKeycloakRoles(Jwt jwt) {
        Set<Role> roles = new LinkedHashSet<>();
        Object realmAccessObj = jwt.getClaim("realm_access");
        if (realmAccessObj instanceof Map<?, ?> realmAccess) {
            Object rawRoles = realmAccess.get("roles");
            if (rawRoles instanceof Collection<?> collection) {
                for (Object item : collection) {
                    if (item instanceof String roleName) {
                        Role mapped = mapRole(roleName);
                        if (mapped != null) {
                            roles.add(mapped);
                        }
                    }
                }
            }
        }
        return roles;
    }

    private Role mapRole(String roleName) {
        String normalized = roleName.trim().toUpperCase();
        if ("ADMIN".equals(normalized) || "ROLE_ADMIN".equals(normalized)) {
            return Role.ROLE_ADMIN;
        }
        if ("EMPLOYEE".equals(normalized) || "ROLE_EMPLOYEE".equals(normalized)) {
            return Role.ROLE_EMPLOYEE;
        }
        return null;
    }
}
