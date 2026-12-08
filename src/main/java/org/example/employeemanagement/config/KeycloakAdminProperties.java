package org.example.employeemanagement.config;

import lombok.Getter;
import lombok.Setter;
import org.springframework.boot.context.properties.ConfigurationProperties;
import org.springframework.stereotype.Component;

@Getter
@Setter
@Component
@ConfigurationProperties(prefix = "keycloak.admin")
public class KeycloakAdminProperties {

    private boolean enabled = false;
    private String serverUrl = "http://localhost:8080";
    private String realm = "employee-management";
    private String clientId = "employee-management-admin";
    private String clientSecret = "";
    private String scope = "";
    private String employeeRole = "EMPLOYEE";
    private String defaultEmployeePassword = "";
}
