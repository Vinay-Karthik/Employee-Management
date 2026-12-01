package org.example.employeemanagement.repository;

import org.example.employeemanagement.entity.Employee;
import org.example.employeemanagement.entity.Role;
import org.springframework.cache.annotation.Cacheable;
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
            value = "SELECT e FROM Employee e LEFT JOIN FETCH e.department",
            countQuery = "SELECT COUNT(e) FROM Employee e"
    )
    Page<Employee> findAllWithDetails(Pageable pageable);

    @Query(
            value = "SELECT e FROM Employee e LEFT JOIN FETCH e.department WHERE e.id = :id",
            countQuery = "SELECT COUNT(e) FROM Employee e WHERE e.id = :id"
    )
    Page<Employee> findByIdWithDetails(@Param("id") Long id, Pageable pageable);

    @Query("SELECT e FROM Employee e LEFT JOIN FETCH e.department WHERE e.id = :id")
    Optional<Employee> findByIdWithDetails(@Param("id") Long id);

    @Cacheable(cacheNames = "users", key = "#username", unless = "#result == null")
    Optional<Employee> findByUsername(String username);

    boolean existsByUsername(String username);

    boolean existsByEmailIgnoreCase(String email);

    boolean existsByDepartmentId(Long departmentId);

    boolean existsByEmailIgnoreCaseAndIdNot(String email, Long id);

    boolean existsByRole(Role role);
}
