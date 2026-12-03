package org.example.employeemanagement.repository;

import org.example.employeemanagement.entity.Department;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;
import org.springframework.stereotype.Repository;

import java.util.Optional;

@Repository
public interface DepartmentRepository extends JpaRepository<Department, Long> {

   @Query("SELECT d FROM Department d LEFT JOIN FETCH d.manager WHERE d.id = :id")
   Optional<Department> findByIdWithManager(@Param("id") Long id);

   @Query(
           value = "SELECT d FROM Department d LEFT JOIN FETCH d.manager",
           countQuery = "SELECT COUNT(d) FROM Department d")
   Page<Department> findAllWithManager(Pageable pageable);

   Optional<Department> findByCodeIgnoreCase(String code);

   boolean existsByNameIgnoreCase(String name);

   boolean existsByCodeIgnoreCase(String code);

   boolean existsByNameIgnoreCaseAndIdNot(String name, Long id);

   boolean existsByCodeIgnoreCaseAndIdNot(String code, Long id);

   boolean existsByManagerId(Long managerId);
}
