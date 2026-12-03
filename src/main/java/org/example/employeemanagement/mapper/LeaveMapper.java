package org.example.employeemanagement.mapper;

import org.example.employeemanagement.dto.LeaveBalanceDto;
import org.example.employeemanagement.dto.LeavePolicyDto;
import org.example.employeemanagement.dto.LeaveRequestDto;
import org.example.employeemanagement.entity.LeaveBalance;
import org.example.employeemanagement.entity.LeavePolicy;
import org.example.employeemanagement.entity.LeaveRequest;
import org.example.employeemanagement.entity.Role;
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

    @Mapping(target = "remainingDays", expression = "java(balance.getRemainingDays())")
    LeaveBalanceDto toBalanceDto(LeaveBalance balance);

    @Mapping(target = "employeeId", source = "employee.id")
    @Mapping(target = "employeeCode", source = "employee.employeeCode")
    @Mapping(target = "employeeName", source = "employee.name")
    @Mapping(target = "departmentId", source = "employee.department.id")
    @Mapping(target = "departmentName", source = "employee.department.name")
    @Mapping(target = "approverId", expression = "java(resolveApproverId(request))")
    @Mapping(target = "approverName", expression = "java(resolveApproverName(request))")
    @Mapping(target = "approverRole", expression = "java(resolveApproverRole(request))")
    LeaveRequestDto toRequestDto(LeaveRequest request);

    default Long resolveApproverId(LeaveRequest request) {
        if (request.getApproverAdmin() != null) {
            return request.getApproverAdmin().getId();
        }
        return request.getApprover() != null ? request.getApprover().getId() : null;
    }

    default String resolveApproverName(LeaveRequest request) {
        if (request.getApproverAdmin() != null) {
            return request.getApproverAdmin().getName();
        }
        return request.getApprover() != null ? request.getApprover().getName() : null;
    }

    default String resolveApproverRole(LeaveRequest request) {
        if (request.getApproverAdmin() != null) {
            return request.getApproverAdmin().getRole().name();
        }
        if (request.getApprover() != null) {
            Role role = request.getApprover().getRole();
            return role != null ? role.name() : Role.ROLE_EMPLOYEE.name();
        }
        return null;
    }
}
