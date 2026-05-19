package com.gtmn_scheduler.gtmn_scheduler;

import java.text.*;
import java.time.LocalDateTime;

import java.util.ArrayList;
public class Calendar {
    ArrayList<Booking> pr1_bookings;
    ArrayList<Booking> pr2_bookings;

    public Calendar() throws ParseException {
        pr1_bookings = new ArrayList<Booking>();
        pr2_bookings = new ArrayList<Booking>();

        LocalDateTime date = LocalDateTime.of(1995,2,20, 0, 0);
        
        for (int i = 1; i < 48*7; i++) {
            System.out.println(date);
            LocalDateTime temp = date.plusMinutes(30);
            System.out.println(temp);
            if (temp.isBefore(date))
                date = temp.plusDays(1);
            else
                date = temp;
        }
    }
}
