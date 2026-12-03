package org.example.employeemanagement.service;

import lombok.RequiredArgsConstructor;
import org.example.employeemanagement.config.AttendanceProperties;
import org.example.employeemanagement.dto.AttendanceDto;
import org.example.employeemanagement.dto.AttendanceSummaryDto;
import org.example.employeemanagement.dto.CheckInRequest;
import org.example.employeemanagement.dto.CheckOutRequest;
import org.example.employeemanagement.dto.ManualAttendanceRequest;
import org.example.employeemanagement.dto.UpdateAttendanceRequest;
import org.example.employeemanagement.entity.*;
import org.example.employeemanagement.exception.DuplicateResourceException;
import org.example.employeemanagement.exception.ResourceNotFoundException;
import org.example.employeemanagement.mapper.AttendanceMapper;
import org.example.employeemanagement.repository.AttendanceRepository;
import org.example.employeemanagement.repository.AttendanceSpecifications;
import org.example.employeemanagement.repository.EmployeeRepository;
import org.example.employeemanagement.repository.HolidayRepository;
import org.example.employeemanagement.repository.LeaveRequestRepository;
import org.example.employeemanagement.security.EmployeeUserDetails;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;
import org.springframework.security.access.AccessDeniedException;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.time.DayOfWeek;
import java.time.Duration;
import java.time.LocalDate;
import java.time.LocalTime;
import java.time.YearMonth;
import java.util.ArrayList;
import java.util.List;
import java.util.Set;
import java.util.stream.Collectors;

@Service
@Transactional
@RequiredArgsConstructor
public class AttendanceService {

   private final AttendanceRepository attendanceRepository;
   private final EmployeeRepository employeeRepository;
   private final HolidayRepository holidayRepository;
   private final LeaveRequestRepository leaveRequestRepository;
   private final AttendanceMapper attendanceMapper;
   private final AttendanceProperties attendanceProperties;

   @Transactional(readOnly = true)
   public Page<AttendanceDto> getAll(
           Long employeeId,
           Long departmentId,
           LocalDate from,
           LocalDate to,
           AttendanceStatus status,
           Pageable pageable,
           EmployeeUserDetails currentUser) {
      if (from != null && to != null && from.isAfter(to)) {
         throw new IllegalArgumentException("'from' date must not be after 'to' date");
      }

      Long effectiveEmployeeId = employeeId;
      if (currentUser.getRole() != Role.ROLE_ADMIN) {
         if (employeeId != null && !employeeId.equals(currentUser.getId())) {
            throw new AccessDeniedException("You do not have permission to access another user's attendance");
         }
         effectiveEmployeeId = currentUser.getId();
      }

      return attendanceRepository
              .findAll(AttendanceSpecifications.withFilters(effectiveEmployeeId, departmentId, from, to, status), pageable)
              .map(attendanceMapper::toDto);
   }

   @Transactional(readOnly = true)
   public Page<AttendanceDto> getByEmployee(Long employeeId, Pageable pageable, EmployeeUserDetails currentUser) {
      Employee emp = employeeRepository.findById(employeeId)
              .orElseThrow(() -> new ResourceNotFoundException("Employee", "id", employeeId));
      checkEmployeeAccess(emp, currentUser);
      return attendanceRepository.findByEmployeeIdWithDetails(employeeId, pageable).map(attendanceMapper::toDto);
   }

   @Transactional(readOnly = true)
   public AttendanceDto getById(Long id, EmployeeUserDetails currentUser) {
      Attendance attendance = attendanceRepository.findByIdWithDetails(id)
              .orElseThrow(() -> new ResourceNotFoundException("Attendance", "id", id));
      checkEmployeeAccess(attendance.getEmployee(), currentUser);
      return attendanceMapper.toDto(attendance);
   }

   @Transactional(readOnly = true)
   public AttendanceSummaryDto getSummary(
           Long employeeId,
           Integer year,
           Integer month,
           EmployeeUserDetails currentUser) {
      Employee emp = employeeRepository.findById(employeeId)
              .orElseThrow(() -> new ResourceNotFoundException("Employee", "id", employeeId));
      checkEmployeeAccess(emp, currentUser);

      LocalDate now = LocalDate.now();
      int targetYear = year != null ? year : now.getYear();
      int targetMonth = month != null ? month : now.getMonthValue();

      YearMonth ym = YearMonth.of(targetYear, targetMonth);
      LocalDate start = ym.atDay(1);
      LocalDate end = ym.atEndOfMonth();

      Set<LocalDate> holidayDates = holidayRepository.findByHolidayDateBetween(start, end).stream()
              .map(Holiday::getHolidayDate)
              .collect(Collectors.toSet());

      int workingDaysInMonth = 0;
      for (LocalDate d = start; !d.isAfter(end); d = d.plusDays(1)) {
         DayOfWeek dow = d.getDayOfWeek();
         if (dow != DayOfWeek.SATURDAY && dow != DayOfWeek.SUNDAY && !holidayDates.contains(d)) {
            workingDaysInMonth++;
         }
      }

      List<Attendance> records = attendanceRepository.findByEmployeeIdAndDateBetween(employeeId, start, end);

      long presentDays = 0;
      long lateDays = 0;
      long halfDays = 0;
      long absentDays = 0;
      long onLeaveDays = 0;
      long holidayDays = 0;
      long totalWorkMinutes = 0;
      long totalOvertimeMinutes = 0;

      for (Attendance record : records) {
         switch (record.getStatus()) {
            case PRESENT -> presentDays++;
            case LATE -> lateDays++;
            case HALF_DAY -> halfDays++;
            case ABSENT -> absentDays++;
            case ON_LEAVE -> onLeaveDays++;
            case HOLIDAY -> holidayDays++;
            case WEEKEND -> {
            }
         }
         if (record.getWorkMinutes() != null) {
            totalWorkMinutes += record.getWorkMinutes();
         }
         if (record.getOvertimeMinutes() != null) {
            totalOvertimeMinutes += record.getOvertimeMinutes();
         }
      }

      return AttendanceSummaryDto.builder()
              .employeeId(emp.getId())
              .employeeCode(emp.getEmployeeCode())
              .employeeName(emp.getName())
              .year(targetYear)
              .month(targetMonth)
              .workingDaysInMonth(workingDaysInMonth)
              .presentDays(presentDays)
              .lateDays(lateDays)
              .halfDays(halfDays)
              .absentDays(absentDays)
              .onLeaveDays(onLeaveDays)
              .holidayDays(holidayDays)
              .totalWorkMinutes(totalWorkMinutes)
              .totalOvertimeMinutes(totalOvertimeMinutes)
              .build();
   }

   public AttendanceDto checkIn(CheckInRequest req, EmployeeUserDetails currentUser) {
      Employee emp = employeeRepository.findByIdWithDetails(req.getEmployeeId())
              .orElseThrow(() -> new ResourceNotFoundException("Employee", "id", req.getEmployeeId()));
      checkEmployeeAccess(emp, currentUser);

      if (!emp.isEnabled() || emp.getEmploymentStatus() == EmploymentStatus.TERMINATED) {
         throw new IllegalStateException("Cannot record attendance for a terminated or disabled employee");
      }

      if (attendanceRepository.findByEmployeeIdAndDate(emp.getId(), req.getDate()).isPresent()) {
         throw new DuplicateResourceException("Attendance already recorded for employee on " + req.getDate());
      }

      AttendanceStatus status = req.getCheckIn().isAfter(attendanceProperties.getLateThreshold())
              ? AttendanceStatus.LATE
              : AttendanceStatus.PRESENT;

      Attendance a = Attendance.builder()
              .employee(emp)
              .date(req.getDate())
              .checkIn(req.getCheckIn())
              .status(status)
              .markedBy(currentUser.getUsername())
              .build();

      return attendanceMapper.toDto(attendanceRepository.save(a));
   }

   public AttendanceDto checkOut(CheckOutRequest req, EmployeeUserDetails currentUser) {
      Employee emp = employeeRepository.findById(req.getEmployeeId())
              .orElseThrow(() -> new ResourceNotFoundException("Employee", "id", req.getEmployeeId()));
      checkEmployeeAccess(emp, currentUser);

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
      if (a.getCheckIn() != null) {
         int workMinutes = (int) Duration.between(a.getCheckIn(), req.getCheckOut()).toMinutes();
         int overtimeMinutes = Math.max(0, workMinutes - attendanceProperties.getStandardWorkMinutes());
         a.setWorkMinutes(workMinutes);
         a.setOvertimeMinutes(overtimeMinutes);
         if (workMinutes < attendanceProperties.getHalfDayThresholdMinutes()) {
            a.setStatus(AttendanceStatus.HALF_DAY);
         }
      }
      return attendanceMapper.toDto(attendanceRepository.save(a));
   }

   public AttendanceDto createManual(ManualAttendanceRequest req, EmployeeUserDetails currentUser) {
      validateTimeRange(req.getCheckIn(), req.getCheckOut());

      Employee emp = employeeRepository.findByIdWithDetails(req.getEmployeeId())
              .orElseThrow(() -> new ResourceNotFoundException("Employee", "id", req.getEmployeeId()));

      if (attendanceRepository.findByEmployeeIdAndDate(emp.getId(), req.getDate()).isPresent()) {
         throw new DuplicateResourceException("Attendance already recorded for employee on " + req.getDate());
      }

      Integer workMinutes = null;
      Integer overtimeMinutes = null;
      if (req.getCheckIn() != null && req.getCheckOut() != null) {
         workMinutes = (int) Duration.between(req.getCheckIn(), req.getCheckOut()).toMinutes();
         overtimeMinutes = Math.max(0, workMinutes - attendanceProperties.getStandardWorkMinutes());
      }

      Attendance a = Attendance.builder()
              .employee(emp)
              .date(req.getDate())
              .checkIn(req.getCheckIn())
              .checkOut(req.getCheckOut())
              .status(req.getStatus())
              .workMinutes(workMinutes)
              .overtimeMinutes(overtimeMinutes)
              .notes(trimToNull(req.getNotes()))
              .markedBy(currentUser.getUsername())
              .build();

      return attendanceMapper.toDto(attendanceRepository.save(a));
   }

   public AttendanceDto update(Long id, UpdateAttendanceRequest req, EmployeeUserDetails currentUser) {
      validateTimeRange(req.getCheckIn(), req.getCheckOut());

      Attendance a = attendanceRepository.findByIdWithDetails(id)
              .orElseThrow(() -> new ResourceNotFoundException("Attendance", "id", id));

      a.setCheckIn(req.getCheckIn());
      a.setCheckOut(req.getCheckOut());
      a.setStatus(req.getStatus());
      a.setNotes(trimToNull(req.getNotes()));
      a.setMarkedBy(currentUser.getUsername());

      if (req.getCheckIn() != null && req.getCheckOut() != null) {
         int workMinutes = (int) Duration.between(req.getCheckIn(), req.getCheckOut()).toMinutes();
         a.setWorkMinutes(workMinutes);
         a.setOvertimeMinutes(Math.max(0, workMinutes - attendanceProperties.getStandardWorkMinutes()));
      } else {
         a.setWorkMinutes(null);
         a.setOvertimeMinutes(null);
      }

      return attendanceMapper.toDto(attendanceRepository.save(a));
   }

   public void delete(Long id) {
      if (!attendanceRepository.existsById(id)) {
         throw new ResourceNotFoundException("Attendance", "id", id);
      }
      attendanceRepository.deleteById(id);
   }

   public int markAbsentForDate(LocalDate date) {
      DayOfWeek dow = date.getDayOfWeek();
      if (dow == DayOfWeek.SATURDAY || dow == DayOfWeek.SUNDAY) {
         return 0;
      }
      if (holidayRepository.existsByHolidayDate(date)) {
         return 0;
      }

      List<Employee> activeEmployees = employeeRepository.findActiveEmployeesOnDate(EmploymentStatus.ACTIVE, date);
      if (activeEmployees.isEmpty()) {
         return 0;
      }

      Set<Long> recordedEmployeeIds = attendanceRepository.findEmployeeIdsByDate(date);
      Set<Long> approvedLeaveEmployeeIds = leaveRequestRepository.findEmployeeIdsWithStatusOnDate(LeaveStatus.APPROVED, date);

      List<Attendance> toSave = new ArrayList<>();
      for (Employee emp : activeEmployees) {
         if (!recordedEmployeeIds.contains(emp.getId()) && !approvedLeaveEmployeeIds.contains(emp.getId())) {
            toSave.add(Attendance.builder()
                    .employee(emp)
                    .date(date)
                    .status(AttendanceStatus.ABSENT)
                    .markedBy("SYSTEM")
                    .build());
         }
      }

      if (toSave.isEmpty()) {
         return 0;
      }
      attendanceRepository.saveAll(toSave);
      return toSave.size();
   }

   private void validateTimeRange(LocalTime checkIn, LocalTime checkOut) {
      if (checkOut != null && checkIn == null) {
         throw new IllegalArgumentException("Check-in time is required when check-out time is provided");
      }
      if (checkIn != null && checkOut != null && !checkOut.isAfter(checkIn)) {
         throw new IllegalArgumentException("Check-out time must be after check-in time");
      }
   }

   private void checkEmployeeAccess(Employee employee, EmployeeUserDetails currentUser) {
      if (currentUser.getRole() != Role.ROLE_ADMIN && !employee.getId().equals(currentUser.getId())) {
         throw new AccessDeniedException("You do not have permission to access another user's attendance");
      }
   }

   private String trimToNull(String value) {
      if (value == null) {
         return null;
      }
      String trimmed = value.trim();
      return trimmed.isEmpty() ? null : trimmed;
   }
}
