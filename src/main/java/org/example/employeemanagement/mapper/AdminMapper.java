package org.example.employeemanagement.mapper;

import org.example.employeemanagement.dto.AdminDto;
import org.example.employeemanagement.entity.Admin;
import org.mapstruct.Mapper;
import org.mapstruct.Mapping;
import org.mapstruct.MappingConstants;
import org.mapstruct.ReportingPolicy;

@Mapper(
        componentModel = MappingConstants.ComponentModel.SPRING,
        unmappedTargetPolicy = ReportingPolicy.ERROR
)
public interface AdminMapper {

    @Mapping(target = "role", expression = "java(admin.getRole().name())")
    AdminDto toDto(Admin admin);
}
