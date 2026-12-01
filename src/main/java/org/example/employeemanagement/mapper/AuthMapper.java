package org.example.employeemanagement.mapper;

import org.example.employeemanagement.dto.auth.AuthResponse;
import org.example.employeemanagement.dto.auth.RegisterRequest;
import org.example.employeemanagement.entity.Employee;
import org.mapstruct.Mapper;
import org.mapstruct.Mapping;
import org.mapstruct.MappingConstants;
import org.mapstruct.Named;
import org.mapstruct.ReportingPolicy;

import java.util.Locale;

@Mapper(
        componentModel = MappingConstants.ComponentModel.SPRING,
        unmappedTargetPolicy = ReportingPolicy.ERROR
)
public interface AuthMapper {

    @Mapping(target = "id", ignore = true)
    @Mapping(target = "username", source = "request.username", qualifiedByName = "trim")
    @Mapping(target = "name", source = "request.username", qualifiedByName = "trim")
    @Mapping(target = "email", source = "request.email", qualifiedByName = "trimLower")
    @Mapping(target = "password", source = "encodedPassword")
    @Mapping(target = "role", constant = "ROLE_ADMIN")
    @Mapping(target = "enabled", constant = "true")
    @Mapping(target = "createdAt", expression = "java(java.time.Instant.now())")
    @Mapping(target = "hireDate", expression = "java(java.time.LocalDate.now())")
    @Mapping(target = "department", ignore = true)
    @Mapping(target = "attendances", ignore = true)
    @Mapping(target = "refreshTokens", ignore = true)
    Employee toAdminEntity(RegisterRequest request, String encodedPassword);

    @Mapping(target = "accessToken", source = "accessToken")
    @Mapping(target = "refreshToken", source = "refreshToken")
    @Mapping(target = "tokenType", source = "tokenType")
    @Mapping(target = "expiresIn", source = "expiresIn")
    @Mapping(target = "username", source = "employee.username")
    @Mapping(target = "role", source = "employee.role")
    AuthResponse toAuthResponse(
            Employee employee,
            String accessToken,
            String refreshToken,
            String tokenType,
            long expiresIn
    );

    @Named("trim")
    default String trim(String value) {
        return value == null ? null : value.trim();
    }

    @Named("trimLower")
    default String trimLower(String value) {
        return value == null ? null : value.trim().toLowerCase(Locale.ROOT);
    }
}
