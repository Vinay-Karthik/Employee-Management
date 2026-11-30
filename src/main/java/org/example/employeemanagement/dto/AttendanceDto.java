package org.example.employeemanagement.dto;

import java.time.LocalDate;
import java.time.LocalTime;

public class AttendanceDto {

    private Long id;
    private Long employeeId;
    private String employeeName;
    private String employeeEmail;
    private LocalDate date;
    private LocalTime checkIn;
    private LocalTime checkOut;

    public AttendanceDto() {}

    public AttendanceDto(Long id, Long employeeId, String employeeName, String employeeEmail,
                         LocalDate date, LocalTime checkIn, LocalTime checkOut) {
        this.id = id;
        this.employeeId = employeeId;
        this.employeeName = employeeName;
        this.employeeEmail = employeeEmail;
        this.date = date;
        this.checkIn = checkIn;
        this.checkOut = checkOut;
    }

    public Long getId() { return id; }
    public void setId(Long id) { this.id = id; }

    public Long getEmployeeId() { return employeeId; }
    public void setEmployeeId(Long employeeId) { this.employeeId = employeeId; }

    public String getEmployeeName() { return employeeName; }
    public void setEmployeeName(String employeeName) { this.employeeName = employeeName; }

    public String getEmployeeEmail() { return employeeEmail; }
    public void setEmployeeEmail(String employeeEmail) { this.employeeEmail = employeeEmail; }

    public LocalDate getDate() { return date; }
    public void setDate(LocalDate date) { this.date = date; }

    public LocalTime getCheckIn() { return checkIn; }
    public void setCheckIn(LocalTime checkIn) { this.checkIn = checkIn; }

    public LocalTime getCheckOut() { return checkOut; }
    public void setCheckOut(LocalTime checkOut) { this.checkOut = checkOut; }
}