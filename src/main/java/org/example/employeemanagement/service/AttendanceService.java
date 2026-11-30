package org.example.employeemanagement.service;

import org.example.employeemanagement.dto.AttendanceDto;
import org.example.employeemanagement.dto.CheckInRequest;
import org.example.employeemanagement.dto.CheckOutRequest;
import org.example.employeemanagement.entity.Attendance;
import org.example.employeemanagement.entity.AttendanceStatus;
import org.example.employeemanagement.entity.Department;
import org.example.employeemanagement.entity.Employee;
import org.example.employeemanagement.exception.DuplicateResourceException;
import org.example.employeemanagement.exception.ResourceNotFoundException;
import org.example.employeemanagement.repository.AttendanceRepository;
import org.example.employeemanagement.repository.EmployeeRepository;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.time.LocalTime;

@Service
@Transactional(readOnly = true)
public class AttendanceService {

    private static final LocalTime LATE_THRESHOLD = LocalTime.of(9, 0);

    private final AttendanceRepository attendanceRepository;
    private final EmployeeRepository employeeRepository;

    public AttendanceService(AttendanceRepository attendanceRepository, EmployeeRepository employeeRepository) {
        this.attendanceRepository = attendanceRepository;
        this.employeeRepository = employeeRepository;
    }

    public Page<AttendanceDto> getAll(Pageable pageable) {
        return attendanceRepository.findAllWithDetails(pageable).map(this::toDto);
    }

    public Page<AttendanceDto> getByEmployee(Long employeeId, Pageable pageable) {
        if (!employeeRepository.existsById(employeeId)) {
            throw new ResourceNotFoundException("Employee", "id", employeeId);
        }
        return attendanceRepository.findByEmployeeIdWithDetails(employeeId, pageable).map(this::toDto);
    }

    public AttendanceDto getById(Long id) {
        Attendance attendance = attendanceRepository.findByIdWithDetails(id)
                .orElseThrow(() -> new ResourceNotFoundException("Attendance", "id", id));
        return toDto(attendance);
    }

    @Transactional
    public AttendanceDto checkIn(CheckInRequest req) {
        Employee emp = employeeRepository.findByIdWithDetails(req.getEmployeeId())
                .orElseThrow(() -> new ResourceNotFoundException("Employee", "id", req.getEmployeeId()));

        if (attendanceRepository.findByEmployeeIdAndDate(emp.getId(), req.getDate()).isPresent()) {
            throw new DuplicateResourceException("Attendance already recorded for employee on " + req.getDate());
        }

        Attendance a = Attendance.builder()
                .employee(emp)
                .date(req.getDate())
                .checkIn(req.getCheckIn())
                .status(req.getCheckIn().isAfter(LATE_THRESHOLD) ? AttendanceStatus.LATE : AttendanceStatus.PRESENT)
                .build();

        return toDto(attendanceRepository.save(a));
    }

    @Transactional
    public AttendanceDto checkOut(CheckOutRequest req) {
        if (!employeeRepository.existsById(req.getEmployeeId())) {
            throw new ResourceNotFoundException("Employee", "id", req.getEmployeeId());
        }

        Attendance a = attendanceRepository.findByEmployeeIdAndDateWithDetails(req.getEmployeeId(), req.getDate())
                .orElseThrow(() -> new ResourceNotFoundException(
                        "Attendance not found for employee " + req.getEmployeeId() + " on " + req.getDate()));

        if (a.getCheckOut() != null) {
            throw new DuplicateResourceException("Employee has already checked out on " + req.getDate());
        }
        if (a.getCheckIn() != null && !req.getCheckOut().isAfter(a.getCheckIn())) {
            throw new IllegalArgumentException("Check-out time must be after check-in time");
        }

        a.setCheckOut(req.getCheckOut());
        return toDto(attendanceRepository.save(a));
    }

    @Transactional
    public void delete(Long id) {
        if (!attendanceRepository.existsById(id)) {
            throw new ResourceNotFoundException("Attendance", "id", id);
        }
        attendanceRepository.deleteById(id);
    }

    private AttendanceDto toDto(Attendance a) {
        Employee e = a.getEmployee();
        Department d = e.getDepartment();
        return AttendanceDto.builder()
                .id(a.getId())
                .employeeId(e.getId())
                .employeeName(e.getName())
                .employeeEmail(e.getEmail())
                .departmentId(d != null ? d.getId() : null)
                .departmentName(d != null ? d.getName() : null)
                .departmentCode(d != null ? d.getCode() : null)
                .date(a.getDate())
                .checkIn(a.getCheckIn())
                .checkOut(a.getCheckOut())
                .status(a.getStatus())
                .build();
    }
}
