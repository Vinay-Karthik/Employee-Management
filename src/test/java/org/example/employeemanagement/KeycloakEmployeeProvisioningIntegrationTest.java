package org.example.employeemanagement;

import com.fasterxml.jackson.databind.ObjectMapper;
import org.example.employeemanagement.entity.Admin;
import org.example.employeemanagement.entity.Role;
import org.example.employeemanagement.exception.KeycloakProvisioningException;
import org.example.employeemanagement.repository.AdminRepository;
import org.example.employeemanagement.repository.EmployeeRepository;
import org.example.employeemanagement.security.TestKeycloakJwtSupport;
import org.example.employeemanagement.service.KeycloakUserProvisioningService;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.autoconfigure.web.servlet.AutoConfigureMockMvc;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.cache.CacheManager;
import org.springframework.http.MediaType;
import org.springframework.test.context.ActiveProfiles;
import org.springframework.test.context.bean.override.mockito.MockitoBean;
import org.springframework.test.web.servlet.MockMvc;

import java.time.Instant;
import java.util.Map;
import java.util.Objects;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

@SpringBootTest
@AutoConfigureMockMvc
@ActiveProfiles("test")
class KeycloakEmployeeProvisioningIntegrationTest {

    private static final String ADMIN_KC_ID = "kc-admin-prov";

    @Autowired
    private MockMvc mockMvc;

    @Autowired
    private ObjectMapper objectMapper;

    @Autowired
    private AdminRepository adminRepository;

    @Autowired
    private EmployeeRepository employeeRepository;

    @Autowired
    private CacheManager cacheManager;

    @MockitoBean
    private KeycloakUserProvisioningService keycloakUserProvisioningService;

    private String adminToken;

    @BeforeEach
    void setUp() {
        cleanAllData();
        adminRepository.save(Admin.builder()
                .keycloakId(ADMIN_KC_ID)
                .username("admin")
                .name("Admin")
                .email("admin@example.com")
                .role(Role.ROLE_ADMIN)
                .enabled(true)
                .createdAt(Instant.now())
                .build());
        adminToken = TestKeycloakJwtSupport.token(ADMIN_KC_ID, "ADMIN");
    }

    @AfterEach
    void tearDown() {
        cleanAllData();
    }

    private void cleanAllData() {
        cacheManager.getCacheNames().forEach(name -> Objects.requireNonNull(cacheManager.getCache(name)).clear());
        employeeRepository.deleteAll();
        adminRepository.deleteAll();
    }

    @Test
    void createEmployeeProvisionsKeycloakUserWhenKeycloakIdOmitted() throws Exception {
        when(keycloakUserProvisioningService.isEnabled()).thenReturn(true);
        when(keycloakUserProvisioningService.createEmployeeUser(
                eq("jane_doe"),
                eq("Jane Doe"),
                eq("jane.doe@example.com"),
                eq("Secret123!")))
                .thenReturn("kc-generated-uuid-1");

        mockMvc.perform(post("/employees")
                        .header("Authorization", "Bearer " + adminToken)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(objectMapper.writeValueAsString(Map.of(
                                "username", "jane_doe",
                                "password", "Secret123!",
                                "name", "Jane Doe",
                                "email", "jane.doe@example.com",
                                "hireDate", "2026-01-15"))))
                .andExpect(status().isCreated())
                .andExpect(jsonPath("$.keycloakId").value("kc-generated-uuid-1"))
                .andExpect(jsonPath("$.username").value("jane_doe"));

        verify(keycloakUserProvisioningService).createEmployeeUser("jane_doe", "Jane Doe", "jane.doe@example.com", "Secret123!");
        assertThat(employeeRepository.findByKeycloakId("kc-generated-uuid-1")).isPresent();
    }

    @Test
    void createEmployeeReturnsBadGatewayAndDoesNotSaveLocallyWhenKeycloakFails() throws Exception {
        when(keycloakUserProvisioningService.isEnabled()).thenReturn(true);
        when(keycloakUserProvisioningService.createEmployeeUser(anyString(), anyString(), anyString(), any()))
                .thenThrow(new KeycloakProvisioningException("Keycloak unavailable"));

        mockMvc.perform(post("/employees")
                        .header("Authorization", "Bearer " + adminToken)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(objectMapper.writeValueAsString(Map.of(
                                "username", "failed_emp",
                                "name", "Failed Emp",
                                "email", "failed@example.com",
                                "hireDate", "2026-01-15"))))
                .andExpect(status().isBadGateway())
                .andExpect(jsonPath("$.message").value("Keycloak unavailable"));

        assertThat(employeeRepository.existsByUsername("failed_emp")).isFalse();
    }
}
