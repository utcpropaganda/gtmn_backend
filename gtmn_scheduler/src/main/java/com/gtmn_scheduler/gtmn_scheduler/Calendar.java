package com.gtmn_scheduler.gtmn_scheduler;

import java.text.*;
import java.time.LocalDateTime;

import java.util.ArrayList;
public class Calendar {
    ArrayList<Booking> pr1_bookings;
    ArrayList<Booking> pr2_bookings;

    public Calendar() throws ParseException {
        init();
    }

    public void init() throws ParseException {
        pr1_bookings = new ArrayList<Booking>();
        pr2_bookings = new ArrayList<Booking>();

        LocalDateTime date = LocalDateTime.of(1995,2,20, 19, 30);
        
        for (int i = 1; i < 48*7; i++) {
            Booking pr1_booking = new Booking(null, date);
            Booking pr2_booking = new Booking(null, date);
            pr1_bookings.add(pr1_booking);
            pr2_bookings.add(pr2_booking);

            LocalDateTime temp = date.plusMinutes(30);
            if (temp.isBefore(date))
                date = temp.plusDays(1);
            else
                date = temp;
            
        }
    }

    public void reset() throws ParseException {
        init();
    }

    public void print() {
		System.out.println("____________________________________________");
        for (int i = 0; i < pr1_bookings.size(); i ++)
        {
            Booking temp1 = pr1_bookings.get(i);
            Booking temp2 = pr2_bookings.get(i);
            System.out.println("pr1: " + temp1.user + " " + temp1.dt.getDayOfWeek() + " " + temp1.dt);
            System.out.println("pr2: " + temp2.user + " " + temp2.dt.getDayOfWeek() + " " + temp2.dt);
        }
    }
}
