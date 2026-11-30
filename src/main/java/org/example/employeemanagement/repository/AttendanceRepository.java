package org.example.employeemanagement.repository;

import org.example.employeemanagement.entity.Attendance;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;
import org.springframework.stereotype.Repository;

import java.time.LocalDate;
import java.util.Optional;

@Repository
public interface AttendanceRepository extends JpaRepository<Attendance, Long> {

    Optional<Attendance> findByEmployeeIdAndDate(Long employeeId, LocalDate date);

    @Query("SELECT a FROM Attendance a LEFT JOIN FETCH a.employee e LEFT JOIN FETCH e.department WHERE e.id = :employeeId AND a.date = :date")
    Optional<Attendance> findByEmployeeIdAndDateWithDetails(@Param("employeeId") Long employeeId, @Param("date") LocalDate date);

    @Query(
            value = "SELECT a FROM Attendance a LEFT JOIN FETCH a.employee e LEFT JOIN FETCH e.department WHERE e.id = :employeeId",
            countQuery = "SELECT COUNT(a) FROM Attendance a WHERE a.employee.id = :employeeId"
    )
    Page<Attendance> findByEmployeeIdWithDetails(@Param("employeeId") Long employeeId, Pageable pageable);

    @Query(
            value = "SELECT a FROM Attendance a LEFT JOIN FETCH a.employee e LEFT JOIN FETCH e.department WHERE LOWER(e.email) = LOWER(:email)",
            countQuery = "SELECT COUNT(a) FROM Attendance a WHERE LOWER(a.employee.email) = LOWER(:email)"
    )
    Page<Attendance> findByEmployeeEmailIgnoreCaseWithDetails(@Param("email") String email, Pageable pageable);

    @Query(
            value = "SELECT a FROM Attendance a LEFT JOIN FETCH a.employee e LEFT JOIN FETCH e.department",
            countQuery = "SELECT COUNT(a) FROM Attendance a"
    )
    Page<Attendance> findAllWithDetails(Pageable pageable);

    @Query("SELECT a FROM Attendance a LEFT JOIN FETCH a.employee e LEFT JOIN FETCH e.department WHERE a.id = :id")
    Optional<Attendance> findByIdWithDetails(@Param("id") Long id);

    boolean existsByEmployeeId(Long employeeId);
}
