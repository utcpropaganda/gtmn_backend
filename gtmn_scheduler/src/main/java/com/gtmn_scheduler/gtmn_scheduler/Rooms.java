package com.gtmn_scheduler.gtmn_scheduler;

public class Rooms {
    private Booking pr1;
    private Booking pr2;

    public Rooms(Booking pr1, Booking pr2) {
        this.pr1 = pr1;
        this.pr2 = pr2;
    }

    public Booking getPr1() {
        return pr1;
    }

    public Booking getPr2() {
        return pr2;
    }

    public Booking getBooking(int roomNumber) {
        if (roomNumber == 1)
            return pr1;
        if (roomNumber == 2)
            return pr2;
        return null;
    }
}
