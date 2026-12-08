package org.example.employeemanagement.service;

import org.example.employeemanagement.config.KeycloakAdminProperties;
import org.example.employeemanagement.exception.DuplicateResourceException;
import org.example.employeemanagement.exception.KeycloakProvisioningException;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.http.HttpHeaders;
import org.springframework.http.HttpMethod;
import org.springframework.http.HttpStatus;
import org.springframework.http.MediaType;
import org.springframework.test.web.client.MockRestServiceServer;
import org.springframework.web.client.RestClient;

import java.net.URI;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.springframework.test.web.client.match.MockRestRequestMatchers.*;
import static org.springframework.test.web.client.response.MockRestResponseCreators.*;

class KeycloakUserProvisioningServiceTest {

    private MockRestServiceServer mockServer;
    private KeycloakUserProvisioningService service;

    @BeforeEach
    void setUp() {
        KeycloakAdminProperties properties = new KeycloakAdminProperties();
        properties.setEnabled(true);
        properties.setServerUrl("http://localhost:8080");
        properties.setRealm("employee-management");
        properties.setClientId("employee-management-admin");
        properties.setClientSecret("test-secret");
        properties.setEmployeeRole("EMPLOYEE");

        RestClient.Builder builder = RestClient.builder();
        mockServer = MockRestServiceServer.bindTo(builder).build();
        service = new KeycloakUserProvisioningService(properties, builder);
    }

    @Test
    void createEmployeeUserUsesClientCredentialsAndAssignsEmployeeRole() {
        mockServer.expect(requestTo("http://localhost:8080/realms/employee-management/protocol/openid-connect/token"))
                .andExpect(method(HttpMethod.POST))
                .andExpect(content().string(org.hamcrest.Matchers.allOf(
                        org.hamcrest.Matchers.containsString("grant_type=client_credentials"),
                        org.hamcrest.Matchers.containsString("client_id=employee-management-admin"),
                        org.hamcrest.Matchers.containsString("client_secret=test-secret"))))
                .andRespond(withSuccess(
                        "{\"access_token\":\"sa-token\",\"expires_in\":60}",
                        MediaType.APPLICATION_JSON));

        HttpHeaders createdHeaders = new HttpHeaders();
        createdHeaders.setLocation(URI.create("http://localhost:8080/admin/realms/employee-management/users/user-uuid-123"));

        mockServer.expect(requestTo("http://localhost:8080/admin/realms/employee-management/users"))
                .andExpect(method(HttpMethod.POST))
                .andExpect(header(HttpHeaders.AUTHORIZATION, "Bearer sa-token"))
                .andExpect(jsonPath("$.username").value("john_doe"))
                .andExpect(jsonPath("$.email").value("john.doe@example.com"))
                .andExpect(jsonPath("$.firstName").value("John"))
                .andExpect(jsonPath("$.lastName").value("Doe"))
                .andExpect(jsonPath("$.enabled").value(true))
                .andExpect(jsonPath("$.credentials[0].value").value("Secret123!"))
                .andExpect(jsonPath("$.credentials[0].temporary").value(false))
                .andRespond(withStatus(HttpStatus.CREATED).headers(createdHeaders));

        mockServer.expect(requestTo("http://localhost:8080/admin/realms/employee-management/roles/EMPLOYEE"))
                .andExpect(method(HttpMethod.GET))
                .andExpect(header(HttpHeaders.AUTHORIZATION, "Bearer sa-token"))
                .andRespond(withSuccess(
                        "{\"id\":\"role-uuid-1\",\"name\":\"EMPLOYEE\"}",
                        MediaType.APPLICATION_JSON));

        mockServer.expect(requestTo("http://localhost:8080/admin/realms/employee-management/users/user-uuid-123/role-mappings/realm"))
                .andExpect(method(HttpMethod.POST))
                .andExpect(header(HttpHeaders.AUTHORIZATION, "Bearer sa-token"))
                .andExpect(jsonPath("$[0].id").value("role-uuid-1"))
                .andExpect(jsonPath("$[0].name").value("EMPLOYEE"))
                .andRespond(withNoContent());

        String keycloakId = service.createEmployeeUser("john_doe", "John Doe", "john.doe@example.com", "Secret123!");

        assertThat(keycloakId).isEqualTo("user-uuid-123");
        mockServer.verify();
    }

    @Test
    void createEmployeeUserPopulatesLastNameForSingleWordName() {
        mockServer.expect(requestTo("http://localhost:8080/realms/employee-management/protocol/openid-connect/token"))
                .andExpect(method(HttpMethod.POST))
                .andRespond(withSuccess(
                        "{\"access_token\":\"sa-token\",\"expires_in\":60}",
                        MediaType.APPLICATION_JSON));

        HttpHeaders createdHeaders = new HttpHeaders();
        createdHeaders.setLocation(URI.create("http://localhost:8080/admin/realms/employee-management/users/user-uuid-single"));

        mockServer.expect(requestTo("http://localhost:8080/admin/realms/employee-management/users"))
                .andExpect(method(HttpMethod.POST))
                .andExpect(jsonPath("$.firstName").value("user7"))
                .andExpect(jsonPath("$.lastName").value("user7"))
                .andRespond(withStatus(HttpStatus.CREATED).headers(createdHeaders));

        mockServer.expect(requestTo("http://localhost:8080/admin/realms/employee-management/roles/EMPLOYEE"))
                .andExpect(method(HttpMethod.GET))
                .andRespond(withSuccess(
                        "{\"id\":\"role-uuid-1\",\"name\":\"EMPLOYEE\"}",
                        MediaType.APPLICATION_JSON));

        mockServer.expect(requestTo("http://localhost:8080/admin/realms/employee-management/users/user-uuid-single/role-mappings/realm"))
                .andExpect(method(HttpMethod.POST))
                .andRespond(withNoContent());

        String keycloakId = service.createEmployeeUser("user7", "user7", "user7@example.com", "Secret123!");

        assertThat(keycloakId).isEqualTo("user-uuid-single");
        mockServer.verify();
    }

    @Test
    void createEmployeeUserMapsKeycloakConflictToDuplicateResourceException() {
        mockServer.expect(requestTo("http://localhost:8080/realms/employee-management/protocol/openid-connect/token"))
                .andExpect(method(HttpMethod.POST))
                .andRespond(withSuccess(
                        "{\"access_token\":\"sa-token\",\"expires_in\":60}",
                        MediaType.APPLICATION_JSON));

        mockServer.expect(requestTo("http://localhost:8080/admin/realms/employee-management/users"))
                .andExpect(method(HttpMethod.POST))
                .andRespond(withStatus(HttpStatus.CONFLICT));

        assertThatThrownBy(() -> service.createEmployeeUser("john_doe", "John Doe", "john.doe@example.com", null))
                .isInstanceOf(DuplicateResourceException.class)
                .hasMessageContaining("Keycloak user already exists");

        mockServer.verify();
    }

    @Test
    void createEmployeeUserRollsBackCreatedKeycloakUserWhenRoleLookupFails() {
        mockServer.expect(requestTo("http://localhost:8080/realms/employee-management/protocol/openid-connect/token"))
                .andExpect(method(HttpMethod.POST))
                .andRespond(withSuccess(
                        "{\"access_token\":\"sa-token\",\"expires_in\":60}",
                        MediaType.APPLICATION_JSON));

        HttpHeaders createdHeaders = new HttpHeaders();
        createdHeaders.setLocation(URI.create("http://localhost:8080/admin/realms/employee-management/users/orphan-uuid"));

        mockServer.expect(requestTo("http://localhost:8080/admin/realms/employee-management/users"))
                .andExpect(method(HttpMethod.POST))
                .andRespond(withStatus(HttpStatus.CREATED).headers(createdHeaders));

        mockServer.expect(requestTo("http://localhost:8080/admin/realms/employee-management/roles/EMPLOYEE"))
                .andExpect(method(HttpMethod.GET))
                .andRespond(withStatus(HttpStatus.NOT_FOUND));

        mockServer.expect(requestTo("http://localhost:8080/admin/realms/employee-management/roles/ROLE_EMPLOYEE"))
                .andExpect(method(HttpMethod.GET))
                .andRespond(withStatus(HttpStatus.NOT_FOUND));

        mockServer.expect(requestTo("http://localhost:8080/admin/realms/employee-management/users/orphan-uuid"))
                .andExpect(method(HttpMethod.DELETE))
                .andRespond(withNoContent());

        assertThatThrownBy(() -> service.createEmployeeUser("orphan", "Orphan User", "orphan@example.com", null))
                .isInstanceOf(KeycloakProvisioningException.class)
                .hasMessageContaining("not found in Keycloak");

        mockServer.verify();
    }

    @Test
    void updateEmployeeUserSyncsProfileFields() {
        mockServer.expect(requestTo("http://localhost:8080/realms/employee-management/protocol/openid-connect/token"))
                .andExpect(method(HttpMethod.POST))
                .andRespond(withSuccess(
                        "{\"access_token\":\"sa-token\",\"expires_in\":60}",
                        MediaType.APPLICATION_JSON));

        mockServer.expect(requestTo("http://localhost:8080/admin/realms/employee-management/users/user-uuid-123"))
                .andExpect(method(HttpMethod.PUT))
                .andExpect(header(HttpHeaders.AUTHORIZATION, "Bearer sa-token"))
                .andExpect(jsonPath("$.email").value("jane.smith@example.com"))
                .andExpect(jsonPath("$.firstName").value("Jane"))
                .andExpect(jsonPath("$.lastName").value("Smith"))
                .andRespond(withNoContent());

        service.updateEmployeeUser("user-uuid-123", "Jane Smith", "jane.smith@example.com");

        mockServer.verify();
    }
}
