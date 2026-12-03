package org.example.employeemanagement.repository;

import org.example.employeemanagement.entity.LeaveBalance;
import org.example.employeemanagement.entity.LeaveType;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;
import org.springframework.stereotype.Repository;

import java.util.List;
import java.util.Optional;

@Repository
public interface LeaveBalanceRepository extends JpaRepository<LeaveBalance, Long> {

    Optional<LeaveBalance> findByEmployeeIdAndLeaveTypeAndLeaveYear(Long employeeId, LeaveType leaveType, int leaveYear);

    @Query("SELECT b FROM LeaveBalance b JOIN FETCH b.employee WHERE b.employee.id = :employeeId AND b.leaveYear = :leaveYear ORDER BY b.leaveType ASC")
    List<LeaveBalance> findByEmployeeIdAndLeaveYearWithEmployee(@Param("employeeId") Long employeeId, @Param("leaveYear") int leaveYear);

    List<LeaveBalance> findByLeaveYear(int leaveYear);

    void deleteByEmployeeId(Long employeeId);
}
