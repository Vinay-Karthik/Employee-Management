package org.example.employeemanagement.service;

import lombok.extern.slf4j.Slf4j;
import org.example.employeemanagement.config.KeycloakAdminProperties;
import org.example.employeemanagement.exception.DuplicateResourceException;
import org.example.employeemanagement.exception.KeycloakProvisioningException;
import org.springframework.core.ParameterizedTypeReference;
import org.springframework.http.MediaType;
import org.springframework.http.ResponseEntity;
import org.springframework.stereotype.Service;
import org.springframework.util.LinkedMultiValueMap;
import org.springframework.util.MultiValueMap;
import org.springframework.web.client.HttpClientErrorException;
import org.springframework.web.client.RestClient;
import org.springframework.web.client.RestClientException;
import org.springframework.web.util.UriComponentsBuilder;

import java.net.URI;
import java.time.Instant;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.function.Function;

@Slf4j
@Service
public class KeycloakUserProvisioningService {

    private static final ParameterizedTypeReference<Map<String, Object>> MAP_TYPE =
            new ParameterizedTypeReference<>() {};
    private static final ParameterizedTypeReference<List<Map<String, Object>>> LIST_OF_MAPS_TYPE =
            new ParameterizedTypeReference<>() {};

    private final KeycloakAdminProperties properties;
    private final RestClient restClient;

    private String cachedAccessToken;
    private Instant tokenExpiresAt = Instant.EPOCH;

    public KeycloakUserProvisioningService(KeycloakAdminProperties properties, RestClient.Builder restClientBuilder) {
        this.properties = properties;
        this.restClient = restClientBuilder.build();
    }

    public boolean isEnabled() {
        return properties.isEnabled();
    }

    public String createEmployeeUser(String username, String fullName, String email, String rawPassword) {
        if (!isEnabled()) {
            return null;
        }
        validateConfiguration();

        String effectivePassword = hasText(rawPassword)
                ? rawPassword.trim()
                : (hasText(properties.getDefaultEmployeePassword()) ? properties.getDefaultEmployeePassword().trim() : null);

        String[] nameParts = splitName(fullName);
        Map<String, Object> payload = new LinkedHashMap<>();
        payload.put("username", username);
        payload.put("email", email);
        payload.put("firstName", nameParts[0]);
        payload.put("lastName", nameParts[1]);
        payload.put("enabled", true);
        payload.put("emailVerified", true);
        payload.put("requiredActions", List.of());
        if (effectivePassword != null) {
            payload.put("credentials", List.of(Map.of(
                    "type", "password",
                    "value", effectivePassword,
                    "temporary", false
            )));
        }

        String userId = createUserInKeycloak(username, payload);
        try {
            Map<String, Object> roleRep = fetchEmployeeRoleRepresentation();
            assignRealmRole(userId, roleRep);
            return userId;
        } catch (RuntimeException ex) {
            deleteUserQuietly(userId);
            if (ex instanceof KeycloakProvisioningException) {
                throw ex;
            }
            throw new KeycloakProvisioningException("Failed to assign employee role in Keycloak: " + ex.getMessage(), ex);
        }
    }

    public void updateEmployeeUser(String keycloakId, String fullName, String email) {
        if (!isEnabled() || !hasText(keycloakId)) {
            return;
        }
        validateConfiguration();

        String[] nameParts = splitName(fullName);
        Map<String, Object> payload = new LinkedHashMap<>();
        payload.put("email", email);
        payload.put("firstName", nameParts[0]);
        payload.put("lastName", nameParts[1]);

        String url = realmAdminBaseUrl() + "/users/" + keycloakId;
        try {
            executeWithTokenRetry(token -> restClient.put()
                    .uri(url)
                    .headers(headers -> headers.setBearerAuth(token))
                    .contentType(MediaType.APPLICATION_JSON)
                    .body(payload)
                    .retrieve()
                    .toBodilessEntity());
        } catch (HttpClientErrorException.Conflict ex) {
            throw new DuplicateResourceException("Keycloak user already exists with email: " + email);
        } catch (HttpClientErrorException.NotFound ex) {
            log.warn("Keycloak user {} not found while updating profile", keycloakId);
        } catch (RestClientException ex) {
            throw new KeycloakProvisioningException("Failed to update user in Keycloak: " + ex.getMessage(), ex);
        }
    }

    public void updateUserEnabled(String keycloakId, boolean enabled) {
        if (!isEnabled() || !hasText(keycloakId)) {
            return;
        }
        validateConfiguration();

        String url = realmAdminBaseUrl() + "/users/" + keycloakId;
        try {
            executeWithTokenRetry(token -> restClient.put()
                    .uri(url)
                    .headers(headers -> headers.setBearerAuth(token))
                    .contentType(MediaType.APPLICATION_JSON)
                    .body(Map.of("enabled", enabled))
                    .retrieve()
                    .toBodilessEntity());
        } catch (HttpClientErrorException.NotFound ex) {
            log.warn("Keycloak user {} not found while updating enabled={}", keycloakId, enabled);
        } catch (RestClientException ex) {
            throw new KeycloakProvisioningException("Failed to update user status in Keycloak: " + ex.getMessage(), ex);
        }
    }

    public void deleteUserQuietly(String keycloakId) {
        if (!isEnabled() || !hasText(keycloakId)) {
            return;
        }
        try {
            validateConfiguration();
            String url = realmAdminBaseUrl() + "/users/" + keycloakId;
            executeWithTokenRetry(token -> restClient.delete()
                    .uri(url)
                    .headers(headers -> headers.setBearerAuth(token))
                    .retrieve()
                    .toBodilessEntity());
        } catch (HttpClientErrorException.NotFound ex) {
            log.debug("Keycloak user {} already absent during cleanup", keycloakId);
        } catch (Exception ex) {
            log.warn("Best-effort Keycloak user deletion failed for {}: {}", keycloakId, ex.getMessage());
        }
    }

    private String createUserInKeycloak(String username, Map<String, Object> payload) {
        String usersUrl = realmAdminBaseUrl() + "/users";
        try {
            ResponseEntity<Void> response = executeWithTokenRetry(token -> restClient.post()
                    .uri(usersUrl)
                    .headers(headers -> headers.setBearerAuth(token))
                    .contentType(MediaType.APPLICATION_JSON)
                    .body(payload)
                    .retrieve()
                    .toBodilessEntity());

            String userId = extractUserIdFromLocation(response.getHeaders().getLocation());
            if (!hasText(userId)) {
                userId = lookupUserIdByUsername(username);
            }
            if (!hasText(userId)) {
                throw new KeycloakProvisioningException("Keycloak created user but did not return user ID");
            }
            return userId;
        } catch (HttpClientErrorException.Conflict ex) {
            throw new DuplicateResourceException("Keycloak user already exists with username or email");
        } catch (RestClientException ex) {
            throw new KeycloakProvisioningException("Failed to create user in Keycloak: " + ex.getMessage(), ex);
        }
    }

    private String lookupUserIdByUsername(String username) {
        String searchUrl = UriComponentsBuilder.fromUriString(realmAdminBaseUrl() + "/users")
                .queryParam("username", username)
                .queryParam("exact", true)
                .toUriString();

        List<Map<String, Object>> users = executeWithTokenRetry(token -> restClient.get()
                .uri(searchUrl)
                .headers(headers -> headers.setBearerAuth(token))
                .retrieve()
                .body(LIST_OF_MAPS_TYPE));

        if (users == null || users.isEmpty()) {
            return null;
        }
        Object id = users.get(0).get("id");
        return id != null ? id.toString() : null;
    }

    private Map<String, Object> fetchEmployeeRoleRepresentation() {
        String configuredRole = hasText(properties.getEmployeeRole()) ? properties.getEmployeeRole().trim() : "EMPLOYEE";
        try {
            return fetchRoleByName(configuredRole);
        } catch (HttpClientErrorException.NotFound ex) {
            String fallbackRole = "EMPLOYEE".equalsIgnoreCase(configuredRole) ? "ROLE_EMPLOYEE" : "EMPLOYEE";
            try {
                return fetchRoleByName(fallbackRole);
            } catch (HttpClientErrorException.NotFound fallbackEx) {
                throw new KeycloakProvisioningException(
                        "Realm role '" + configuredRole + "' not found in Keycloak realm '" + properties.getRealm() + "'",
                        fallbackEx);
            }
        } catch (RestClientException ex) {
            throw new KeycloakProvisioningException("Failed to fetch employee role from Keycloak: " + ex.getMessage(), ex);
        }
    }

    private Map<String, Object> fetchRoleByName(String roleName) {
        String roleUrl = realmAdminBaseUrl() + "/roles/" + roleName;
        Map<String, Object> role = executeWithTokenRetry(token -> restClient.get()
                .uri(roleUrl)
                .headers(headers -> headers.setBearerAuth(token))
                .retrieve()
                .body(MAP_TYPE));
        if (role == null || !role.containsKey("id")) {
            throw new KeycloakProvisioningException("Invalid role representation returned from Keycloak for role: " + roleName);
        }
        return role;
    }

    private void assignRealmRole(String userId, Map<String, Object> roleRepresentation) {
        String roleMappingUrl = realmAdminBaseUrl() + "/users/" + userId + "/role-mappings/realm";
        try {
            executeWithTokenRetry(token -> restClient.post()
                    .uri(roleMappingUrl)
                    .headers(headers -> headers.setBearerAuth(token))
                    .contentType(MediaType.APPLICATION_JSON)
                    .body(List.of(roleRepresentation))
                    .retrieve()
                    .toBodilessEntity());
        } catch (RestClientException ex) {
            throw new KeycloakProvisioningException("Failed to assign role in Keycloak: " + ex.getMessage(), ex);
        }
    }

    private <T> T executeWithTokenRetry(Function<String, T> call) {
        String token = getAdminAccessToken(false);
        try {
            return call.apply(token);
        } catch (HttpClientErrorException.Unauthorized ex) {
            String refreshedToken = getAdminAccessToken(true);
            return call.apply(refreshedToken);
        }
    }

    private synchronized String getAdminAccessToken(boolean forceRefresh) {
        if (!forceRefresh && cachedAccessToken != null && Instant.now().isBefore(tokenExpiresAt)) {
            return cachedAccessToken;
        }

        String tokenUrl = baseServerUrl() + "/realms/" + properties.getRealm().trim() + "/protocol/openid-connect/token";
        MultiValueMap<String, String> form = new LinkedMultiValueMap<>();
        form.add("grant_type", "client_credentials");
        form.add("client_id", properties.getClientId().trim());
        form.add("client_secret", properties.getClientSecret());
        if (hasText(properties.getScope())) {
            form.add("scope", properties.getScope().trim());
        }

        try {
            Map<String, Object> tokenResponse = restClient.post()
                    .uri(tokenUrl)
                    .contentType(MediaType.APPLICATION_FORM_URLENCODED)
                    .body(form)
                    .retrieve()
                    .body(MAP_TYPE);

            if (tokenResponse == null || !hasText(asString(tokenResponse.get("access_token")))) {
                throw new KeycloakProvisioningException("Keycloak service-account token response did not contain access_token");
            }

            cachedAccessToken = asString(tokenResponse.get("access_token"));
            long expiresIn = parseExpiresIn(tokenResponse.get("expires_in"));
            tokenExpiresAt = Instant.now().plusSeconds(Math.max(0, expiresIn - 30));
            return cachedAccessToken;
        } catch (RestClientException ex) {
            cachedAccessToken = null;
            tokenExpiresAt = Instant.EPOCH;
            throw new KeycloakProvisioningException("Failed to authenticate service account with Keycloak: " + ex.getMessage(), ex);
        }
    }

    private void validateConfiguration() {
        if (!hasText(properties.getServerUrl())
                || !hasText(properties.getRealm())
                || !hasText(properties.getClientId())
                || !hasText(properties.getClientSecret())) {
            throw new KeycloakProvisioningException(
                    "Keycloak service-account provisioning requires server-url, realm, client-id, and client-secret");
        }
    }

    private String realmAdminBaseUrl() {
        return baseServerUrl() + "/admin/realms/" + properties.getRealm().trim();
    }

    private String baseServerUrl() {
        String url = properties.getServerUrl().trim();
        while (url.endsWith("/")) {
            url = url.substring(0, url.length() - 1);
        }
        return url;
    }

    private String extractUserIdFromLocation(URI location) {
        if (location == null || !hasText(location.getPath())) {
            return null;
        }
        String path = location.getPath();
        int lastSlash = path.lastIndexOf('/');
        if (lastSlash < 0 || lastSlash == path.length() - 1) {
            return null;
        }
        return path.substring(lastSlash + 1);
    }

    private String[] splitName(String fullName) {
        String trimmed = fullName == null ? "" : fullName.trim();
        if (trimmed.isEmpty()) {
            return new String[]{"Employee", "Employee"};
        }
        String[] parts = trimmed.split("\\s+", 2);
        return parts.length == 2 ? parts : new String[]{parts[0], parts[0]};
    }

    private long parseExpiresIn(Object value) {
        if (value instanceof Number number) {
            return number.longValue();
        }
        if (value instanceof String str && hasText(str)) {
            try {
                return Long.parseLong(str.trim());
            } catch (NumberFormatException ignored) {
                return 60L;
            }
        }
        return 60L;
    }

    private String asString(Object value) {
        return value != null ? value.toString() : null;
    }

    private boolean hasText(String value) {
        return value != null && !value.trim().isEmpty();
    }
}
