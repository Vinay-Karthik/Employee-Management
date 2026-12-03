package org.example.employeemanagement.mapper;

import org.example.employeemanagement.dto.*;
import org.example.employeemanagement.entity.*;
import org.mapstruct.Mapper;
import org.mapstruct.Mapping;
import org.mapstruct.MappingConstants;
import org.mapstruct.ReportingPolicy;

@Mapper(
        componentModel = MappingConstants.ComponentModel.SPRING,
        unmappedTargetPolicy = ReportingPolicy.ERROR
)
public interface PayrollMapper {

    @Mapping(target = "employeeId", source = "employee.id")
    @Mapping(target = "employeeCode", source = "employee.employeeCode")
    @Mapping(target = "employeeName", source = "employee.name")
    SalaryStructureDto toSalaryStructureDto(SalaryStructure salaryStructure);

    @Mapping(target = "year", source = "payYear")
    @Mapping(target = "month", source = "payMonth")
    PayrollRunDto toPayrollRunDto(PayrollRun run);

    PayrollAdjustmentDto toAdjustmentDto(PayrollAdjustment adjustment);

    @Mapping(target = "payrollRunId", source = "payrollRun.id")
    @Mapping(target = "year", source = "payrollRun.payYear")
    @Mapping(target = "month", source = "payrollRun.payMonth")
    @Mapping(target = "runStatus", source = "payrollRun.status")
    @Mapping(target = "employeeId", source = "employee.id")
    @Mapping(target = "employeeCode", source = "employee.employeeCode")
    @Mapping(target = "employeeName", source = "employee.name")
    @Mapping(target = "departmentName", source = "employee.department.name")
    PayslipDto toPayslipDto(Payslip payslip);
}
