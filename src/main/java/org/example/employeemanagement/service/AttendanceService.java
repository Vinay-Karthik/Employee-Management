package org.example.employeemanagement.service;

import org.example.employeemanagement.dto.AttendanceDto;
import org.example.employeemanagement.dto.CheckInRequest;
import org.example.employeemanagement.dto.CheckOutRequest;
import org.example.employeemanagement.entity.Attendance;
import org.example.employeemanagement.entity.AttendanceStatus;
import org.example.employeemanagement.entity.Employee;
import org.example.employeemanagement.exception.ResourceNotFoundException;
import org.example.employeemanagement.repository.AttendanceRepository;
import org.example.employeemanagement.repository.EmployeeRepository;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.time.LocalDate;
import java.time.LocalTime;

@Service
@Transactional(readOnly = true)
public class AttendanceService {

    private final AttendanceRepository attendanceRepository;
    private final EmployeeRepository employeeRepository;

    private static final LocalTime LATE_THRESHOLD = LocalTime.of(9, 0);

    public AttendanceService(AttendanceRepository attendanceRepository, EmployeeRepository employeeRepository) {
        this.attendanceRepository = attendanceRepository;
        this.employeeRepository = employeeRepository;
    }

    public Page<AttendanceDto> getAll(Pageable pageable) {
        return attendanceRepository.findAllWithEmployeeAndDepartment(pageable).map(this::toDto);
    }

    public Page<AttendanceDto> getByEmployee(Long employeeId, Pageable pageable) {
        return attendanceRepository.findByEmployeeIdWithEmployee(employeeId, pageable).map(this::toDto);
    }

    public AttendanceDto getById(Long id) {
        return attendanceRepository.findByIdWithEmployee(id)
                .map(this::toDto)
                .orElseThrow(() -> new ResourceNotFoundException("Attendance", "id", id));
    }

    @Transactional
    public AttendanceDto checkIn(CheckInRequest req) {
        Employee emp = employeeRepository.findById(req.getEmployeeId())
                .orElseThrow(() -> new ResourceNotFoundException("Employee", "id", req.getEmployeeId()));

        Attendance a = new Attendance();
        a.setEmployee(emp);
        a.setDate(req.getDate());
        a.setCheckIn(req.getCheckIn());
        a.setStatus(req.getCheckIn().isAfter(LATE_THRESHOLD) ? AttendanceStatus.LATE : AttendanceStatus.PRESENT);

        return toDto(attendanceRepository.save(a));
    }

    @Transactional
    public AttendanceDto checkOut(CheckOutRequest req) {
        Attendance a = attendanceRepository.findByEmployeeIdAndDate(req.getEmployeeId(), req.getDate())
                .orElseThrow(() -> new ResourceNotFoundException("Attendance not found"));

        a.setCheckOut(req.getCheckOut());
        return toDto(attendanceRepository.save(a));
    }

    @Transactional
    public void delete(Long id) {
        attendanceRepository.deleteById(id);
    }

    private AttendanceDto toDto(Attendance a) {
        Employee e = a.getEmployee();
        return new AttendanceDto(a.getId(), e.getId(), e.getName(), e.getEmail(), a.getDate(), a.getCheckIn(), a.getCheckOut());
    }
}