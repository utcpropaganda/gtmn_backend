package com.gtmn_scheduler.gtmn_scheduler;

import java.time.LocalDateTime;

public class Booking {
    User user;
    LocalDateTime dt;

    public Booking(User user, LocalDateTime dt) {
        this.user = user;
        this.dt = dt;
    }

    public User getUser() {
        return user;
    }

    public LocalDateTime getDt() {
        return dt;
    }

    public void setUser(User user) {
        this.user = user;
    }
}
