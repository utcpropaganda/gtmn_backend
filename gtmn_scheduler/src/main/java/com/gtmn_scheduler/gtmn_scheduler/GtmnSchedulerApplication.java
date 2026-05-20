package com.gtmn_scheduler.gtmn_scheduler;

import java.text.ParseException;

import org.springframework.boot.SpringApplication;
import org.springframework.boot.autoconfigure.SpringBootApplication;

@SpringBootApplication
public class GtmnSchedulerApplication {

	public static void main(String[] args) throws ParseException {
		Calendar c = new Calendar();
		//User u1 = new User(1, "csarzen3", 1);
		//c.pr1_bookings.get(48*6).setUser(u1);
		//c.print();
		//c.reset();
		//c.print();
		SpringApplication.run(GtmnSchedulerApplication.class, args);
	}

}
