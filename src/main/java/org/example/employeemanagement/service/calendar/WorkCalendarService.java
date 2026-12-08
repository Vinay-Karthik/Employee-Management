package org.example.employeemanagement.service.calendar;

import lombok.RequiredArgsConstructor;
import org.example.employeemanagement.service.HolidayService;
import org.springframework.stereotype.Service;

import java.time.LocalDate;
import java.util.List;
import java.util.Set;

/**
 * Unified calendar facade combining cached holiday lookups with the configured {@link WorkingDayPolicy}.
 */
@Service
@RequiredArgsConstructor
public class WorkCalendarService {

    private final HolidayService holidayService;
    private final WorkingDayPolicy workingDayPolicy;

    public boolean isWorkingDay(LocalDate date) {
        Set<LocalDate> holidays = holidayService.getHolidayDatesBetween(date, date);
        return workingDayPolicy.isWorkingDay(date, holidays);
    }

    public List<LocalDate> getWorkingDates(LocalDate startDate, LocalDate endDate) {
        Set<LocalDate> holidays = holidayService.getHolidayDatesBetween(startDate, endDate);
        return workingDayPolicy.getWorkingDates(startDate, endDate, holidays);
    }

    public int countWorkingDays(LocalDate startDate, LocalDate endDate) {
        return getWorkingDates(startDate, endDate).size();
    }
}
