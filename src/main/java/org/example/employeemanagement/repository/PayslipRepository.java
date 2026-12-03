package org.example.employeemanagement.repository;

import org.example.employeemanagement.entity.PayrollRunStatus;
import org.example.employeemanagement.entity.Payslip;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;
import org.springframework.stereotype.Repository;

import java.util.Collection;
import java.util.Optional;

@Repository
public interface PayslipRepository extends JpaRepository<Payslip, Long> {

    @Query(
            value = "SELECT p FROM Payslip p JOIN FETCH p.payrollRun r JOIN FETCH p.employee e LEFT JOIN FETCH e.department WHERE r.id = :runId",
            countQuery = "SELECT COUNT(p) FROM Payslip p WHERE p.payrollRun.id = :runId")
    Page<Payslip> findByPayrollRunIdWithDetails(@Param("runId") Long runId, Pageable pageable);

    @Query(
            value = "SELECT p FROM Payslip p JOIN FETCH p.payrollRun r JOIN FETCH p.employee e LEFT JOIN FETCH e.department WHERE e.id = :employeeId AND r.status IN :statuses",
            countQuery = "SELECT COUNT(p) FROM Payslip p WHERE p.employee.id = :employeeId AND p.payrollRun.status IN :statuses")
    Page<Payslip> findByEmployeeIdAndRunStatusInWithDetails(
            @Param("employeeId") Long employeeId,
            @Param("statuses") Collection<PayrollRunStatus> statuses,
            Pageable pageable);

    @Query("SELECT p FROM Payslip p JOIN FETCH p.payrollRun r JOIN FETCH p.employee e LEFT JOIN FETCH e.department LEFT JOIN FETCH p.adjustments WHERE p.id = :id")
    Optional<Payslip> findByIdWithDetails(@Param("id") Long id);

    boolean existsByEmployeeId(Long employeeId);
}
