package org.example.employeemanagement.service.calendar;

import java.time.LocalDate;
import java.util.List;
import java.util.Set;

/**
 * Strategy defining which calendar dates count as working days given a set of holidays.
 */
public interface WorkingDayPolicy {

    boolean isWorkingDay(LocalDate date, Set<LocalDate> holidays);

    List<LocalDate> getWorkingDates(LocalDate startDate, LocalDate endDate, Set<LocalDate> holidays);
}
