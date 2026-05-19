package com.gtmn_scheduler.gtmn_scheduler;

public class User {
    private int id;
    private String username;

    public User(int id, String username) {
        this.id = id;
        this.username = username;
    }

    public int getUserId() {
        return id;
    }

    public String getUsername() {
        return username;
    }
}
