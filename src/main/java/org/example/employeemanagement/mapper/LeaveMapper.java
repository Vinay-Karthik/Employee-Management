package org.example.employeemanagement.mapper;

import org.example.employeemanagement.dto.LeaveBalanceDto;
import org.example.employeemanagement.dto.LeavePolicyDto;
import org.example.employeemanagement.dto.LeaveRequestDto;
import org.example.employeemanagement.entity.LeaveBalance;
import org.example.employeemanagement.entity.LeavePolicy;
import org.example.employeemanagement.entity.LeaveRequest;
import org.mapstruct.Mapper;
import org.mapstruct.Mapping;
import org.mapstruct.MappingConstants;
import org.mapstruct.ReportingPolicy;

@Mapper(
        componentModel = MappingConstants.ComponentModel.SPRING,
        unmappedTargetPolicy = ReportingPolicy.ERROR
)
public interface LeaveMapper {

    LeavePolicyDto toPolicyDto(LeavePolicy policy);

    @Mapping(target = "employeeId", source = "employee.id")
    @Mapping(target = "employeeCode", source = "employee.employeeCode")
    @Mapping(target = "employeeName", source = "employee.name")
    @Mapping(target = "remainingDays", expression = "java(balance.getRemainingDays())")
    LeaveBalanceDto toBalanceDto(LeaveBalance balance);

    @Mapping(target = "employeeId", source = "employee.id")
    @Mapping(target = "employeeCode", source = "employee.employeeCode")
    @Mapping(target = "employeeName", source = "employee.name")
    @Mapping(target = "departmentId", source = "employee.department.id")
    @Mapping(target = "departmentName", source = "employee.department.name")
    @Mapping(target = "approverId", source = "approver.id")
    @Mapping(target = "approverName", source = "approver.name")
    LeaveRequestDto toRequestDto(LeaveRequest request);
}
