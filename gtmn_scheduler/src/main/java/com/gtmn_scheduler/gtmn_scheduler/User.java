package com.gtmn_scheduler.gtmn_scheduler;

public class User {
    private int id;
    private String username; // this will be email
    private int discordid; // this will be used for discord bot
    // might need more stuff eventually

    public User(int id, String username, int discordid) {
        this.id = id;
        this.username = username;
        this.discordid = discordid;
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
}
