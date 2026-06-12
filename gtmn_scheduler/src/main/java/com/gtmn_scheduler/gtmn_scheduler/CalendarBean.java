package com.gtmn_scheduler.gtmn_scheduler;

import org.springframework.stereotype.Component;
import java.text.ParseException;

@Component
public class CalendarBean {
    private Calendar calendar;

    public CalendarBean() {
        try {
            calendar = new Calendar();
        }
        catch (ParseException e) {
            throw new RuntimeException(e);
        }
    }

    public Calendar getCalendar() {
        return calendar;
    }
}