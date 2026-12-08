package org.example.employeemanagement.service.calendar;

import org.springframework.stereotype.Component;

import java.time.DayOfWeek;
import java.time.LocalDate;
import java.util.ArrayList;
import java.util.List;
import java.util.Set;

/**
 * Standard Monday-to-Friday workweek policy excluding public holidays.
 */
@Component
public class StandardMonFriWorkingDayPolicy implements WorkingDayPolicy {

    public static final StandardMonFriWorkingDayPolicy INSTANCE = new StandardMonFriWorkingDayPolicy();

    @Override
    public boolean isWorkingDay(LocalDate date, Set<LocalDate> holidays) {
        DayOfWeek dow = date.getDayOfWeek();
        return dow != DayOfWeek.SATURDAY
                && dow != DayOfWeek.SUNDAY
                && (holidays == null || !holidays.contains(date));
    }

    @Override
    public List<LocalDate> getWorkingDates(LocalDate startDate, LocalDate endDate, Set<LocalDate> holidays) {
        List<LocalDate> workingDates = new ArrayList<>();
        for (LocalDate d = startDate; !d.isAfter(endDate); d = d.plusDays(1)) {
            if (isWorkingDay(d, holidays)) {
                workingDates.add(d);
            }
        }
        return workingDates;
    }
}
