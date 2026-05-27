package com.gtmn_scheduler.gtmn_scheduler;

import java.text.ParseException;

import java.time.LocalDateTime;

import org.springframework.boot.SpringApplication;
import org.springframework.boot.autoconfigure.SpringBootApplication;

@SpringBootApplication
public class GtmnSchedulerApplication {

	public static void chrisTestStuff() throws ParseException {
		Calendar c = new Calendar();
		LocalDateTime date = LocalDateTime.of(1995,2,20, 19, 30);
		String s = c.book(1, "canweffplease", 1, 1, date, 0.5);
		System.out.println(s);
		s = c.book(1, "canweffplease", 1, 1, date, 2);
		System.out.println(s);
		s = c.book(1, "canweffplease", 1, 1, date.plusMinutes(30), 3);
		System.out.println(s);
		s = c.book(1, "canweffplease", 1, 1, date.plusMinutes(30), 2.5);
		System.out.println(s);
		s = c.remove(1, "canweffplease", 1, 1, date.plusMinutes(30));
		System.out.println(s);
		s = c.book(1, "canweffplease", 1, 1, date.plusMinutes(60), 2.5);
		System.out.println(s);
		User u = c.who_has(1, date);
		System.out.println(u);
		u = c.who_has(1, date.plusDays(1));
		System.out.println(u);
	}

	public static void main(String[] args) throws ParseException {
		
		//User u1 = new User(1, "csarzen3", 1);
		//c.pr1_bookings.get(48*6).setUser(u1);
		//c.print();
		//c.reset();
		//c.print();
		chrisTestStuff();
		SpringApplication.run(GtmnSchedulerApplication.class, args);
	}

}
