package org.example.employeemanagement.mapper;

import org.example.employeemanagement.dto.DepartmentDto;
import org.example.employeemanagement.entity.Department;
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
public interface DepartmentMapper {

    @Mapping(target = "department_id", source = "id")
    DepartmentDto toDto(Department department);

    @Mapping(target = "id", ignore = true)
    @Mapping(target = "name", source = "name", qualifiedByName = "trim")
    @Mapping(target = "code", source = "code", qualifiedByName = "trimUpper")
    @Mapping(target = "employees", ignore = true)
    Department toEntity(DepartmentDto dto);

    @Mapping(target = "id", ignore = true)
    @Mapping(target = "name", source = "name", qualifiedByName = "trim")
    @Mapping(target = "code", source = "code", qualifiedByName = "trimUpper")
    @Mapping(target = "employees", ignore = true)
    void updateEntity(DepartmentDto dto, @MappingTarget Department department);

    @Named("trim")
    default String trim(String value) {
        return value == null ? null : value.trim();
    }

    @Named("trimUpper")
    default String trimUpper(String value) {
        return value == null ? null : value.trim().toUpperCase(Locale.ROOT);
    }
}
