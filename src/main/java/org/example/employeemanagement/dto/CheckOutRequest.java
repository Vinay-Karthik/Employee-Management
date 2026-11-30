package org.example.employeemanagement.dto;

import java.time.LocalDate;
import java.time.LocalTime;

public class CheckOutRequest {

    private Long employeeId;
    private LocalDate date;
    private LocalTime checkOut;

    public CheckOutRequest() {}

    public Long getEmployeeId() { return employeeId; }
    public void setEmployeeId(Long employeeId) { this.employeeId = employeeId; }

    public LocalDate getDate() { return date; }
    public void setDate(LocalDate date) { this.date = date; }

    public LocalTime getCheckOut() { return checkOut; }
    public void setCheckOut(LocalTime checkOut) { this.checkOut = checkOut; }
}