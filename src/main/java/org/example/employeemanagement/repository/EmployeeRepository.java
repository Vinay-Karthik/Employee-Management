package org.example.employeemanagement.repository;

import org.example.employeemanagement.entity.Employee;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;
import org.springframework.stereotype.Repository;

import java.util.Optional;

@Repository
public interface EmployeeRepository extends JpaRepository<Employee, Long> {

    @Query(
            value = "SELECT e FROM Employee e LEFT JOIN FETCH e.department LEFT JOIN FETCH e.user",
            countQuery = "SELECT COUNT(e) FROM Employee e"
    )
    Page<Employee> findAllWithDetails(Pageable pageable);

    @Query("SELECT e FROM Employee e LEFT JOIN FETCH e.department LEFT JOIN FETCH e.user WHERE e.id = :id")
    Optional<Employee> findByIdWithDetails(@Param("id") Long id);

    Optional<Employee> findByEmailIgnoreCase(String email);

    Optional<Employee> findByUserId(Long userId);

    boolean existsByDepartmentId(Long departmentId);

    boolean existsByEmailIgnoreCase(String email);

    boolean existsByEmailIgnoreCaseAndIdNot(String email, Long id);
}
