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
    HashMap<String, Integer> time_to_index; // 

    public Calendar() throws ParseException {
        init();
    }

    public String CheckHealth() {
        return "OK";
    }

    // calendar start up
    public void init() throws ParseException {
        //pr1_bookings = new ArrayList<Booking>();
        //pr2_bookings = new ArrayList<Booking>();
        pr_bookings = new ArrayList<Rooms>();
        users_with_bookings = new HashMap<>(); // cached for accessing user's hours 
        time_to_index = new HashMap<>();

        LocalDateTime date = LocalDateTime.of(1995,2,20, 19, 30);
        
        for (int i = 0; i < 48*7; i++) {
            Booking pr1_booking = new Booking(null, date);
            Booking pr2_booking = new Booking(null, date);
            pr_bookings.add(new Rooms(pr1_booking, pr2_booking));
            time_to_index.put(formatDateToString(date), i);

            LocalDateTime temp = date.plusMinutes(30);
            if (temp.isBefore(date))
                date = temp.plusDays(1);
            else
                date = temp;
            
        }
    }

    // {!reserve} {1} {monday 7:30pm} {3}
    // command, room, startTime, duration
    // TODO: might have to uh do some firebase auth token passing or a validation method once firebase is ready
    public String reserve(int id, String username, int discordid, int roomNumber, LocalDateTime startTime, double duration) {
        if (duration == 0)
            return "fail, duration 0";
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
            return "fail, time invalid";
        int i = time_to_index.get(timekey);
        int start_i = i;
        booking = pr_bookings.get(i).getBooking(roomNumber);
        if (booking == null) 
            return "fail, roomNumber invalid";


        // need to implement time wrap check and increment check on user owning room
        // time valid
        // check to see if possible
        while (i < start_i + duration*2)
        {
            if (i >= pr_bookings.size())
                return "fail, time out of bounds";
            booking = pr_bookings.get(i).getBooking(roomNumber);
            if (booking.user != null)
                return "fail, " + booking.getUser().getUserId() + " has room";

            i += 1;
        }
        //books
        i = start_i;
        while (i < start_i + duration*2)
        {
            booking = pr_bookings.get(i).getBooking(roomNumber);
            booking.setUser(user);
            user.subtractHours(0.5);
            i += 1;
        }
        
        users_with_bookings.put(user.getUserId(), user);

        return "success";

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
    public String cancel(int id, String username, int discordid, int roomNumber, LocalDateTime startTime) {
        User user = getUserFromId(id, username, discordid);
        if (user.getHours() == 3.0)
            return "fail, no hours booked";

        Booking booking;
        String timekey = formatDateToString(startTime);
        if (time_to_index.get(timekey) == null)
            return "fail, invalid time";
        int i = time_to_index.get(timekey);
        booking = pr_bookings.get(i).getBooking(roomNumber);
        if (booking == null || booking.getUser() != user)
            return "fail, you do not have this room at this time";

        while (i < pr_bookings.size()) {
            booking = pr_bookings.get(i).getBooking(roomNumber);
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
            r.getBooking(roomNumber).getUser();
        }
        return null;
    }

    public String display() {
        // send a simple list of reservations 
        // discord bot and web will handle
        // pretty picture
        return "fail, display not implemented";
    }

    private double getUserHours(int id, String username, int discordid) {
        User user = getUserFromId(id, username, discordid);
        return user.getHours();
    }

    // TODO: implement :D
    // returns current hours user has available
    public String hours() {
        return "fail, not implemented";
    }

    public String record() {
        return "fail, not implemented";
    }

    public String unrecord() {
        return "fail, not implmeneted";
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
            if (temp1.getUser() != null)
                System.out.println("pr1: " + temp1.user.getUsername() + " " + temp1.dt.getDayOfWeek() + " " + temp1.dt);
            if (temp2.getUser() != null)
                System.out.println("pr2: " + temp2.user.getUsername() + " " + temp2.dt.getDayOfWeek() + " " + temp2.dt);
        }
    }
}
