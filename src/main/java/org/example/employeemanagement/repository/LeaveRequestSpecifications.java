package org.example.employeemanagement.repository;

import jakarta.persistence.criteria.Join;
import jakarta.persistence.criteria.JoinType;
import jakarta.persistence.criteria.Predicate;
import org.example.employeemanagement.entity.*;
import org.springframework.data.jpa.domain.Specification;

import java.time.LocalDate;
import java.util.ArrayList;
import java.util.List;

public final class LeaveRequestSpecifications {

    private LeaveRequestSpecifications() {
    }

    public static Specification<LeaveRequest> withFilters(
            Long employeeId,
            Long departmentId,
            LeaveStatus status,
            LeaveType leaveType,
            LocalDate from,
            LocalDate to,
            Long viewerScopeEmployeeId) {
        return (root, query, cb) -> {
            if (query != null && query.getResultType() != Long.class && query.getResultType() != long.class) {
                var empFetch = root.fetch("employee", JoinType.LEFT);
                empFetch.fetch("department", JoinType.LEFT);
                root.fetch("approver", JoinType.LEFT);
                query.distinct(true);
            }

            List<Predicate> predicates = new ArrayList<>();

            if (viewerScopeEmployeeId != null) {
                Join<LeaveRequest, Employee> employeeJoin = root.join("employee", JoinType.LEFT);
                Join<Employee, Department> departmentJoin = employeeJoin.join("department", JoinType.LEFT);
                predicates.add(cb.or(
                        cb.equal(employeeJoin.get("id"), viewerScopeEmployeeId),
                        cb.equal(employeeJoin.get("manager").get("id"), viewerScopeEmployeeId),
                        cb.equal(departmentJoin.get("manager").get("id"), viewerScopeEmployeeId)
                ));
            }

            if (employeeId != null) {
                predicates.add(cb.equal(root.get("employee").get("id"), employeeId));
            }
            if (departmentId != null) {
                predicates.add(cb.equal(root.get("employee").get("department").get("id"), departmentId));
            }
            if (status != null) {
                predicates.add(cb.equal(root.get("status"), status));
            }
            if (leaveType != null) {
                predicates.add(cb.equal(root.get("leaveType"), leaveType));
            }
            if (from != null) {
                predicates.add(cb.greaterThanOrEqualTo(root.get("endDate"), from));
            }
            if (to != null) {
                predicates.add(cb.lessThanOrEqualTo(root.get("startDate"), to));
            }

            return cb.and(predicates.toArray(Predicate[]::new));
        };
    }
}
