package org.example.employeemanagement.controller;

import jakarta.validation.Valid;
import jakarta.validation.constraints.Positive;
import lombok.RequiredArgsConstructor;
import org.example.employeemanagement.dto.*;
import org.example.employeemanagement.security.EmployeeUserDetails;
import org.example.employeemanagement.service.PayrollService;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;
import org.springframework.data.web.PageableDefault;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.web.bind.annotation.*;

@RestController
@RequestMapping("/payroll")
@RequiredArgsConstructor
public class PayrollController {

    private final PayrollService payrollService;

    @PostMapping("/runs")
    @PreAuthorize("hasRole('ADMIN')")
    public ResponseEntity<PayrollRunDto> generateRun(
            @Valid @RequestBody GeneratePayrollRunRequest request,
            @AuthenticationPrincipal EmployeeUserDetails currentUser) {
        return ResponseEntity.status(HttpStatus.CREATED)
                .body(payrollService.generateOrRegenerateRun(request, currentUser));
    }

    @GetMapping("/runs")
    @PreAuthorize("hasRole('ADMIN')")
    public ResponseEntity<Page<PayrollRunDto>> getAllRuns(
            @PageableDefault(page = 0, size = 10, sort = "generatedAt") Pageable pageable) {
        return ResponseEntity.ok(payrollService.getAllRuns(pageable));
    }

    @GetMapping("/runs/{runId}")
    @PreAuthorize("hasRole('ADMIN')")
    public ResponseEntity<PayrollRunDto> getRunById(@PathVariable @Positive Long runId) {
        return ResponseEntity.ok(payrollService.getRunById(runId));
    }

    @GetMapping("/runs/{runId}/payslips")
    @PreAuthorize("hasRole('ADMIN')")
    public ResponseEntity<Page<PayslipDto>> getRunPayslips(
            @PathVariable @Positive Long runId,
            @PageableDefault(page = 0, size = 20, sort = "id") Pageable pageable) {
        return ResponseEntity.ok(payrollService.getRunPayslips(runId, pageable));
    }

    @PostMapping("/runs/{runId}/payslips/{payslipId}/adjustments")
    @PreAuthorize("hasRole('ADMIN')")
    public ResponseEntity<PayslipDto> addAdjustment(
            @PathVariable @Positive Long runId,
            @PathVariable @Positive Long payslipId,
            @Valid @RequestBody AddPayrollAdjustmentRequest request) {
        return ResponseEntity.status(HttpStatus.CREATED)
                .body(payrollService.addAdjustment(runId, payslipId, request));
    }

    @PatchMapping("/runs/{runId}/finalize")
    @PreAuthorize("hasRole('ADMIN')")
    public ResponseEntity<PayrollRunDto> finalizeRun(@PathVariable @Positive Long runId) {
        return ResponseEntity.ok(payrollService.finalizeRun(runId));
    }

    @PatchMapping("/runs/{runId}/mark-paid")
    @PreAuthorize("hasRole('ADMIN')")
    public ResponseEntity<PayrollRunDto> markPaid(@PathVariable @Positive Long runId) {
        return ResponseEntity.ok(payrollService.markPaid(runId));
    }

    @GetMapping("/my-payslips")
    @PreAuthorize("hasRole('EMPLOYEE')")
    public ResponseEntity<Page<PayslipDto>> getMyPayslips(
            @PageableDefault(page = 0, size = 10, sort = "id") Pageable pageable,
            @AuthenticationPrincipal EmployeeUserDetails currentUser) {
        return ResponseEntity.ok(payrollService.getMyPayslips(pageable, currentUser));
    }

    @GetMapping("/payslips/{id}")
    public ResponseEntity<PayslipDto> getPayslipById(
            @PathVariable @Positive Long id,
            @AuthenticationPrincipal EmployeeUserDetails currentUser) {
        return ResponseEntity.ok(payrollService.getPayslipById(id, currentUser));
    }
}
