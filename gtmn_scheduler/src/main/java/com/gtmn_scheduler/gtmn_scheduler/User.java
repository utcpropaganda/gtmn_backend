package com.gtmn_scheduler;

public class User {
    int id;
    String username;

    public User(int id, String username)
    {
        this.id = id;
        this.username = username;
    }

    public int getUserId()
    {
        return id;
    }

    public String getUserName()
    {
        return username;
    }
}


