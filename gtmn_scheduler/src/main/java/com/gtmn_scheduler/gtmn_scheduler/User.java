package com.gtmn_scheduler.gtmn_scheduler;

public class User {
    private static final int UNDECLARED = 0;
    private static final int OFFICER = 1;
    private static final int MEMBER = 2;

    private int id;
    private String username; // this will be email
    private int discordid; // this will be used for discord bot
    // might need more stuff eventually
    private double hours; // represents how many hours a user has available to reserve
    private int privilege = UNDECLARED;

    public User(int id, String username, int discordid) {
        this.id = id;
        this.username = username;
        this.discordid = discordid;
        this.hours = 3.0;
    }

    public int getUserId() {
        return id;
    }

    public String getUsername() {
        return username;
    }

    public int getDiscordid() {
        return discordid;
    }

    public double getHours() {
        return hours;
    }
    // returns true if subtraction went through, use this to subtract from 
    public boolean subtractHours(double subtrahend) {
        if (subtrahend > hours || subtrahend < 0)
            return false;
        hours = hours - subtrahend;
        return true;
    }
    public boolean addHours(double addend) {
        if (addend < 0)
            return false;
        hours = hours + addend;
        return true;
    }

    public int privilegeLookup() {
        // TODO: some firebase search for user perms
        return OFFICER;
    }
}
