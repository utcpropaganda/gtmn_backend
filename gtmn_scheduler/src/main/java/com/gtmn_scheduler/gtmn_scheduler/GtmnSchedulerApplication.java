package com.gtmn_scheduler.gtmn_scheduler;

import java.text.ParseException;

import org.springframework.boot.SpringApplication;
import org.springframework.boot.autoconfigure.SpringBootApplication;

@SpringBootApplication
public class GtmnSchedulerApplication {

	public static void main(String[] args) throws ParseException {
		Calendar c = new Calendar();
		SpringApplication.run(GtmnSchedulerApplication.class, args);
	}

}
