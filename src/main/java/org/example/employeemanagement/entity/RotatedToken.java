package org.example.employeemanagement.entity;

import org.example.employeemanagement.security.EmployeeUserDetails;

public record RotatedToken(EmployeeUserDetails user, String refreshToken) {
}
