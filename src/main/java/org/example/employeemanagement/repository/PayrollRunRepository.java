package org.example.employeemanagement.repository;

import org.example.employeemanagement.entity.PayrollRun;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.stereotype.Repository;

import java.util.Optional;

@Repository
public interface PayrollRunRepository extends JpaRepository<PayrollRun, Long> {

    Optional<PayrollRun> findByPayYearAndPayMonth(int payYear, int payMonth);
}
