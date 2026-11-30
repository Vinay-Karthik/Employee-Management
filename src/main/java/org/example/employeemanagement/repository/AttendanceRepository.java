package org.example.employeemanagement.repository;

import org.example.employeemanagement.entity.Attendance;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Query;
import org.springframework.stereotype.Repository;

import java.time.LocalDate;
import java.util.Optional;

@Repository
public interface AttendanceRepository extends JpaRepository<Attendance, Long> {

    Optional<Attendance> findByEmployeeIdAndDate(Long employeeId, LocalDate date);

    @Query("SELECT a FROM Attendance a LEFT JOIN FETCH a.employee WHERE a.employee.id = :employeeId")
    Page<Attendance> findByEmployeeIdWithEmployee(Long employeeId, Pageable pageable);

    @Query("SELECT a FROM Attendance a LEFT JOIN FETCH a.employee LEFT JOIN FETCH a.employee.department")
    Page<Attendance> findAllWithEmployeeAndDepartment(Pageable pageable);

    @Query("SELECT a FROM Attendance a LEFT JOIN FETCH a.employee WHERE a.id = :id")
    Optional<Attendance> findByIdWithEmployee(Long id);
}