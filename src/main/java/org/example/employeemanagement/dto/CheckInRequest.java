package org.example.employeemanagement.dto;

import java.time.LocalDate;
import java.time.LocalTime;

public class CheckInRequest {

    private Long employeeId;
    private LocalDate date;
    private LocalTime checkIn;

    public CheckInRequest() {}

    public Long getEmployeeId() { return employeeId; }
    public void setEmployeeId(Long employeeId) { this.employeeId = employeeId; }

    public LocalDate getDate() { return date; }
    public void setDate(LocalDate date) { this.date = date; }

    public LocalTime getCheckIn() { return checkIn; }
    public void setCheckIn(LocalTime checkIn) { this.checkIn = checkIn; }
}