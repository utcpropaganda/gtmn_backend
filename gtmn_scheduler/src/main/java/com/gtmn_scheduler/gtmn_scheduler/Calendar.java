package com.gtmn_scheduler.gtmn_scheduler;

import java.text.*;
import java.time.LocalDateTime;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.Map;

import org.springframework.cglib.core.Local;
public class Calendar {
    //ArrayList<Booking> pr1_bookings;
    //ArrayList<Booking> pr2_bookings;
    ArrayList<Rooms> pr_bookings;
    HashMap<Integer, User> users_with_bookings;
    HashMap<String, Integer> time_to_index;

    public Calendar() throws ParseException {
        init();
    }

    // calendar start up
    public void init() throws ParseException {
        //pr1_bookings = new ArrayList<Booking>();
        //pr2_bookings = new ArrayList<Booking>();
        pr_bookings = new ArrayList<Rooms>();
        users_with_bookings = new HashMap<>();
        time_to_index = new HashMap<>();

        LocalDateTime date = LocalDateTime.of(1995,2,20, 19, 30);
        
        for (int i = 0; i < 48*7; i++) {
            Booking pr1_booking = new Booking(null, date);
            Booking pr2_booking = new Booking(null, date);
            //pr1_bookings.add(pr1_booking);
            //pr2_bookings.add(pr2_booking);
            pr_bookings.add(new Rooms(pr1_booking, pr2_booking));
            time_to_index.put(formatDateToString(date), i);
            //System.out.println(formatDateToString(date));

            LocalDateTime temp = date.plusMinutes(30);
            if (temp.isBefore(date))
                date = temp.plusDays(1);
            else
                date = temp;
            
        }
    }

    // TODO: might have to uh do some firebase auth token passing or a validation method once firebase is ready
    public String book(int id, String username, int discordid, int roomNumber, LocalDateTime startTime, double duration) {
        //time is valid, duration is valid, room number valid
        //

        //validating user, checking hours
        User user = getUserFromId(id, username, discordid);

        if (user.getHours() - duration < 0)
            return "fail, not enough hours: " + user.getHours();

        //check to see if duration is 0.5 -> 3.0, abs to make sure it is positive
        double d = duration * 10;
        int dint = (int)d;
        double dround = (double)dint/10;
        //System.out.println("ladeda " + dint + " " + dround + " " + Math.abs(duration));
        if (dint % 5 != 0 || dround != Math.abs(duration)) {
            
            return "fail, duration needs to be 0.5 -> 3.0";
        }

        // check to see if room number valid and time in 30 min increments, gets index with i
        Booking booking;
        String timekey = formatDateToString(startTime);
        if (time_to_index.get(timekey) == null)
            return "fail, time needs to be in 30 minute increments";
        int i = time_to_index.get(timekey);
        int start_i = i;
        if (roomNumber == 1) {
            booking = pr_bookings.get(i).getPr1();
        }
        else if (roomNumber == 2) {
            booking = pr_bookings.get(i).getPr2();
        }
        else
            return "fail, incorrect room number";


        // need to implement time wrap check and increment check on user owning room
        // time valid
        // check to see if possible
        while (i < start_i + duration*2)
        {
            if (roomNumber == 1) {
                booking = pr_bookings.get(i).getPr1();
            }
            else if (roomNumber == 2) {
                booking = pr_bookings.get(i).getPr2();
            }
            if (i >= pr_bookings.size())
                return "fail, out of bounds";
            if (booking.user != null)
                return "fail, " + booking.getUser().getUserId() + " has room";

            i += 1;
        }
        //books
        i = start_i;
        while (i < start_i + duration*2)
        {
            if (roomNumber == 1) {
                booking = pr_bookings.get(i).getPr1();
            }
            else if (roomNumber == 2) {
                booking = pr_bookings.get(i).getPr2();
            }
            booking.setUser(user);
            user.subtractHours(0.5);
            i += 1;
        }
        
        users_with_bookings.put(user.getUserId(), user);

        return "success";
        //return "fail";
        //return username;

    }

    private User getUserFromId(int id, String username, int discordid) {
        User user;
        if (users_with_bookings.containsKey(id))
            user = users_with_bookings.get(id);
        else
            user = new User(id, username, discordid);
        return user;
    }

    // TODO: need some type of firebase user auth
    public String remove(int id, String username, int discordid, int roomNumber, LocalDateTime startTime) {
        User user = getUserFromId(id, username, discordid);

        Booking booking;
        String timekey = formatDateToString(startTime);
        if (time_to_index.get(timekey) == null)
            return "fail, time needs to be in 30 minute increments";
        int i = time_to_index.get(timekey);
        if (roomNumber == 1) {
            booking = pr_bookings.get(i).getPr1();
        }
        else if (roomNumber == 2) {
            booking = pr_bookings.get(i).getPr2();
        }
        else
            return "fail, incorrect room number";

        while (i < pr_bookings.size()) {
            System.out.println(i);
            if (roomNumber == 1) {
                booking = pr_bookings.get(i).getPr1();
            }
            else if (roomNumber == 2) {
                booking = pr_bookings.get(i).getPr2();
            }
            if (booking.getUser() == null || booking.getUser().getUserId() != user.getUserId())
                return "success";
            booking.setUser(null);
            i += 1;
            user.addHours(0.5);
        }
        return "success";
    }

    public User who_has(int roomNumber, LocalDateTime startTime) {
        if (time_to_index.containsKey(formatDateToString(startTime))) {
            Rooms r = pr_bookings.get(time_to_index.get(formatDateToString(startTime)));
            if (roomNumber == 1)
                return r.getPr1().getUser();
            if (roomNumber == 2)
                return r.getPr2().getUser();
        }
        return null;
    }


    // might not want to do idk, too specific?
    public String book_now(int id, String username, int discordid, int roomNumber, double duration) {
        LocalDateTime curDateTime = LocalDateTime.now();
        // 2 cases, get cur hour, if min < 30 or min > 30
        return "success";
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
        for (int i = 0; i < pr_bookings.size(); i ++)
        {
            Booking temp1 = pr_bookings.get(i).getPr1();
            Booking temp2 = pr_bookings.get(i).getPr2();
            System.out.println("pr1: " + temp1.user + " " + temp1.dt.getDayOfWeek() + " " + temp1.dt);
            System.out.println("pr2: " + temp2.user + " " + temp2.dt.getDayOfWeek() + " " + temp2.dt);
        }
    }
}
