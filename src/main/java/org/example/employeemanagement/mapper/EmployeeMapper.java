package org.example.employeemanagement.mapper;

import org.example.employeemanagement.dto.CreateEmployeeRequest;
import org.example.employeemanagement.dto.EmployeeDto;
import org.example.employeemanagement.dto.UpdateEmployeeRequest;
import org.example.employeemanagement.entity.Department;
import org.example.employeemanagement.entity.Employee;
import org.mapstruct.Mapper;
import org.mapstruct.Mapping;
import org.mapstruct.MappingConstants;
import org.mapstruct.MappingTarget;
import org.mapstruct.Named;
import org.mapstruct.ReportingPolicy;

import java.util.Locale;

@Mapper(
        componentModel = MappingConstants.ComponentModel.SPRING,
        unmappedTargetPolicy = ReportingPolicy.ERROR
)
public interface EmployeeMapper {

    @Mapping(target = "employee_Id", source = "id")
    @Mapping(target = "departmentId", source = "department.id")
    @Mapping(target = "departmentName", source = "department.name")
    @Mapping(target = "departmentCode", source = "department.code")
    EmployeeDto toDto(Employee employee);

    @Mapping(target = "id", ignore = true)
    @Mapping(target = "username", source = "request.username", qualifiedByName = "trim")
    @Mapping(target = "name", source = "request.name", qualifiedByName = "trim")
    @Mapping(target = "email", source = "request.email", qualifiedByName = "trimLower")
    @Mapping(target = "password", source = "encodedPassword")
    @Mapping(target = "role", constant = "ROLE_EMPLOYEE")
    @Mapping(target = "enabled", constant = "true")
    @Mapping(target = "createdAt", expression = "java(java.time.Instant.now())")
    @Mapping(target = "hireDate", source = "request.hireDate")
    @Mapping(target = "department", source = "department")
    @Mapping(target = "attendances", ignore = true)
    @Mapping(target = "refreshTokens", ignore = true)
    Employee toEntity(CreateEmployeeRequest request, String encodedPassword, Department department);

    @Mapping(target = "id", ignore = true)
    @Mapping(target = "username", ignore = true)
    @Mapping(target = "name", source = "request.name", qualifiedByName = "trim")
    @Mapping(target = "email", source = "request.email", qualifiedByName = "trimLower")
    @Mapping(target = "password", ignore = true)
    @Mapping(target = "role", ignore = true)
    @Mapping(target = "enabled", ignore = true)
    @Mapping(target = "createdAt", ignore = true)
    @Mapping(target = "hireDate", source = "request.hireDate")
    @Mapping(target = "department", source = "department")
    @Mapping(target = "authorities", ignore = true)
    @Mapping(target = "attendances", ignore = true)
    @Mapping(target = "refreshTokens", ignore = true)
    void updateEntity(UpdateEmployeeRequest request, Department department, @MappingTarget Employee employee);

    @Named("trim")
    default String trim(String value) {
        return value == null ? null : value.trim();
    }

    @Named("trimLower")
    default String trimLower(String value) {
        return value == null ? null : value.trim().toLowerCase(Locale.ROOT);
    }
}
