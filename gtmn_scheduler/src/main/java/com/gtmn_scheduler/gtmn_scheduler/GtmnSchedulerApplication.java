package com.gtmn_scheduler.gtmn_scheduler;

import java.text.ParseException;

import java.time.LocalDateTime;

import org.springframework.boot.SpringApplication;
import org.springframework.boot.autoconfigure.SpringBootApplication;

@SpringBootApplication
public class GtmnSchedulerApplication {

	/* TESTS
		 - reserveing when noone has: pass : GOOD
		 - reserveing when someone has: fail : GOOD
		 - reserveing overflow to next week: fail : GOOD
		 - reserveing more than 3 hr: fail : GOOD
		 - reserveing 0 hr: fail : BAD
		 - reserveing all 3 hr in .5 increments: pass : GOOD
		 - reserve time not in 30 min inc : fail: GOOD
		 - reserveing hr not in .5 inc: fail : GOOD
		 - reserve pr not 1 or 2: fail : GOOD
		 - reserve day overlap: pass: GOOD
	*/

	public static void TestReserve() throws ParseException {
		Calendar c = new Calendar();
		
		LocalDateTime date = LocalDateTime.of(1995,2,20, 19, 30); // mon 7:30 pm start of week
		String s = c.reserve(1, "test1", 1, 1, date, .5);
		System.out.println("Test 1: " + s);
		
		s = c.reserve(2, "test2", 2, 1, date, 1);
		System.out.println("Test 2: " + s);

		date = LocalDateTime.of(1995, 2, 27, 18, 30);
		s = c.reserve(3, "test3", 3, 1, date, 3);
		System.out.println("Test3: " + s);

		date = LocalDateTime.of(1995, 2, 20, 19,30);
		s = c.reserve( 4, "test4", 4, 2, date, 3.5);
		System.out.println("Test4: "+ s);

		s = c.reserve(5,"test5",5, 2, date, 0);
		System.out.println("Test5: " + s);

		date = LocalDateTime.of(1995, 2, 21, 10, 30);
		s = c.reserve(6,"user6",6,1,date,.5);
		date = LocalDateTime.of(1995, 2, 21, 11, 30);
		String s2 = c.reserve(6,"user6",6,1,date,.5);
		date = LocalDateTime.of(1995, 2, 21, 12, 30);
		String s3 = c.reserve(6,"user6",6,1,date,.5);
		date = LocalDateTime.of(1995, 2, 21, 13, 30);
		String s4 = c.reserve(6,"user6",6,1,date,.5);
		date = LocalDateTime.of(1995, 2, 21, 14, 30);
		String s5 = c.reserve(6,"user6",6,1,date,.5);
		date = LocalDateTime.of(1995, 2, 21, 15, 30);
		String s6 = c.reserve(6,"user6",6,1,date,.5);
		System.out.println("Test 6: " + s + s2+s3+s4+s5+s6);

		date = LocalDateTime.of(1995, 2, 20, 21, 20);
		s = c.reserve(7, "user7", 7, 2, date, 2);
		System.out.println("Test 7: " + s);

		date = LocalDateTime.of(1995, 2, 23, 21, 20);
		s = c.reserve(8, "user8", 8, 1, date, .2);
		System.out.println("Test 8: " + s);

		date = LocalDateTime.of(1995, 2, 23, 21, 30);
		s = c.reserve(9, "user9", 9, 3, date, .5);
		System.out.println("Test 9: " + s);

		date = LocalDateTime.of(1995, 2, 24, 23, 30);
		s = c.reserve(10, "user10", 10, 2, date, 2);
		System.out.println("Test 10: " + s);
		c.print();
	}

	/* TESTS
		 - Pre: reserve some times 
		 - cancel reserveing: pass : GOOD
		 - cancel reserveing user doesn't have: fail : GOOD
		 - cancel null reserveing: fail : GOOD
		 - cancel reserveing starting from middle: pass: GOOD
		 - cancel reserveing from different pr: fail: 
	*/

	public static void TestCancel() throws ParseException {
		Calendar c = new Calendar();
		LocalDateTime date = LocalDateTime.of(1995, 2, 20 ,19, 30);

		c.reserve(1, "user1", 1, 1, date, 0.5);
		c.reserve(2, "user2", 2, 1, date.plusDays(1),1.5);
		c.reserve(3, "user3", 3, 1, date.plusDays(2), 3);

		System.out.println("before removal!");
		c.print();

		String s = c.cancel(1, "user1", 1, 1, date);
		System.out.println("TEST1: " + s);

		s = c.cancel(2, "user2", 2, 1, date);
		System.out.println("Test2: " + s);

		s = c.cancel(1,"user1", 1, 1, date.plusHours(1));
		System.out.println("Test3: " + s);
		
		LocalDateTime date2 = date.plusDays(1).plusMinutes(30);
		s = c.cancel(2, "user2", 2, 1, date2);
		System.out.println("Test4: " + s);

		date2 = date.plusDays(1);
		s = c.cancel(2, "user2", 2, 2, date2);
		System.out.println("Test 5: " + s);

		c.print();
	}

	public static void main(String[] args) throws ParseException {
		//TestReserve();
		//TestCancel();
		SpringApplication.run(GtmnSchedulerApplication.class, args);
	}

}
