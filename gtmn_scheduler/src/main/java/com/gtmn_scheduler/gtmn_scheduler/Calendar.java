package com.gtmn_scheduler.gtmn_scheduler;

import java.text.*;
import java.time.LocalDateTime;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.Map;
public class Calendar {
    ArrayList<Booking> pr1_bookings;
    ArrayList<Booking> pr2_bookings;
    HashMap<Integer, User> users_with_bookings;
    HashMap<String, Integer> time_to_index;

    public Calendar() throws ParseException {
        init();
    }

    // calendar start up
    public void init() throws ParseException {
        pr1_bookings = new ArrayList<Booking>();
        pr2_bookings = new ArrayList<Booking>();
        users_with_bookings = new HashMap<>();
        time_to_index = new HashMap<>();

        LocalDateTime date = LocalDateTime.of(1995,2,20, 19, 30);
        
        for (int i = 0; i < 48*7; i++) {
            Booking pr1_booking = new Booking(null, date);
            Booking pr2_booking = new Booking(null, date);
            pr1_bookings.add(pr1_booking);
            pr2_bookings.add(pr2_booking);
            time_to_index.put(formatDateToString(date), i);
            //System.out.println(formatDateToString(date));

            LocalDateTime temp = date.plusMinutes(30);
            if (temp.isBefore(date))
                date = temp.plusDays(1);
            else
                date = temp;
            
        }
    }

    public User book(int id, String username, int discordid, int roomNumber, String startTime, float duration) {
        //time is valid, duration is valid, room number valid
        //
        User user;
        if (users_with_bookings.containsKey(id))
            user = users_with_bookings.get(id);
        else
            user = new User(id, username, discordid);
        return user;

    }

    // resets calendar for week
    public void reset() throws ParseException {
        init();
    }

    public String formatDateToString(LocalDateTime dt) {
        return dt.getDayOfWeek() + " " + dt.getHour() + " " + dt.getMinute();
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
