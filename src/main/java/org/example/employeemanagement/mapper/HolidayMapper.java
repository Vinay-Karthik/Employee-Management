package org.example.employeemanagement.mapper;

import org.example.employeemanagement.dto.HolidayDto;
import org.example.employeemanagement.entity.Holiday;
import org.mapstruct.Mapper;
import org.mapstruct.MappingConstants;
import org.mapstruct.ReportingPolicy;

@Mapper(
        componentModel = MappingConstants.ComponentModel.SPRING,
        unmappedTargetPolicy = ReportingPolicy.ERROR
)
public interface HolidayMapper {

    HolidayDto toDto(Holiday holiday);
}
