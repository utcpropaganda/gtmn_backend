package com.gtmn_scheduler.gtmn_scheduler;

import org.springframework.web.bind.annotation.*;
import java.util.*;

import java.text.ParseException;

@RestController
@RequestMapping("/api")
public class Controller {
    private final CalendarBean cBean;

    public Controller(CalendarBean cBean) {
        this.cBean = cBean;
    }

    @GetMapping("/healthcheck")
    public String checkHealth() {
        return "OK";
    }

    @GetMapping("/calendar_healthcheck")
    public String calendarHealthCheck() {
        return cBean.getCalendar().CheckHealth();
    }

    @GetMapping("/init")
    public String init() {
        try {
            cBean.getCalendar().init();
            return "success";
        }
        catch (ParseException e) {
            return "fail";
        }
    }

    // TODO: need to take in id, username, discordid, roomnumber, date
    @GetMapping("/reserve")
    public String reserve() {
        return "not implemented";
    }

    @GetMapping("/cancel")
    public String cancel() {
        return "not implemented";
    }

    @GetMapping("/who_has")
    public String who_has() {
        return "not implemented";
    }

    @GetMapping("/display")
    public String display() {
        return cBean.getCalendar().display();
    }

    @GetMapping("/hours")
    public String hours() {
        return cBean.getCalendar().hours();
    }

    @GetMapping("/record")
    public String record() {
        return cBean.getCalendar().record();
    }

    @GetMapping("/unrecord")
    public String unrecord() {
        return cBean.getCalendar().unrecord();
    }
}
