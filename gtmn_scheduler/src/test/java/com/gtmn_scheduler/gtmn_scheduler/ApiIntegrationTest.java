package com.gtmn_scheduler.gtmn_scheduler;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.net.URI;
import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;
import java.time.Duration;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.concurrent.CompletableFuture;

import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.context.annotation.Import;

import com.jayway.jsonpath.JsonPath;

@SpringBootTest(webEnvironment = SpringBootTest.WebEnvironment.RANDOM_PORT)
@Import(ClockTestConfig.class)
class ApiIntegrationTest {
    static final String KEY = "test-key"; // from src/test/resources/application.properties
    static final String ALICE = "1489290466573947033";
    static final String BOB = "222222222222222222";

    @Value("${local.server.port}")
    int port;
    @Autowired
    Calendar calendar;
    @Autowired
    MutableClock clock;

    final HttpClient http = HttpClient.newBuilder()
            .proxy(HttpClient.Builder.NO_PROXY)
            .version(HttpClient.Version.HTTP_1_1)
            .connectTimeout(Duration.ofSeconds(5))
            .build();

    record Resp(int status, String body) {
        <T> T json(String path) {
            return JsonPath.read(body, path);
        }

        double num(String path) {
            return ((Number) json(path)).doubleValue();
        }

        String error() {
            return json("$.error");
        }
    }

    @BeforeEach
    void freshCalendar() {
        clock.setLocal(MutableClock.WEEK_START);
        calendar.reset();
    }


    HttpRequest.Builder request(String path, String key) {
        HttpRequest.Builder b = HttpRequest.newBuilder(URI.create("http://localhost:" + port + path))
                .timeout(Duration.ofSeconds(10));
        if (key != null)
            b.header("X-Api-Key", key);
        return b;
    }

    Resp send(HttpRequest req) throws Exception {
        HttpResponse<String> r = http.send(req, HttpResponse.BodyHandlers.ofString());
        return new Resp(r.statusCode(), r.body());
    }

    Resp get(String path) throws Exception {
        return send(request(path, KEY).GET().build());
    }

    Resp post(String path, String json) throws Exception {
        return send(request(path, KEY).header("Content-Type", "application/json")
                .POST(HttpRequest.BodyPublishers.ofString(json)).build());
    }

    static String reserveJson(String id, Object room, String day, String time, Object duration) {
        return "{\"discordId\":\"" + id + "\",\"room\":" + room + ",\"day\":\"" + day + "\",\"time\":\"" + time
                + "\",\"duration\":" + duration + "}";
    }

    Resp reserve(String id, int room, String day, String time, double duration) throws Exception {
        return post("/api/reservations", reserveJson(id, room, day, time, duration));
    }


    @Test
    void healthcheckNeedsNoKey() throws Exception {
        Resp r = send(request("/api/healthcheck", null).GET().build());
        assertEquals(200, r.status());
        assertEquals("OK", r.body());
    }

    @Test
    void everythingElseNeedsTheRightKey() throws Exception {
        for (String key : new String[] {null, "", "wrong", "TEST-KEY", "test-key-extra", "test"}) {
            Resp r = send(request("/api/schedule", key).GET().build());
            assertEquals(401, r.status(), "key: [" + key + "]");
            assertEquals("UNAUTHORIZED", r.error());

            r = send(request("/api/reservations", key).header("Content-Type", "application/json")
                    .POST(HttpRequest.BodyPublishers.ofString(reserveJson(ALICE, 1, "tuesday", "20:00", 1))).build());
            assertEquals(401, r.status());
            r = send(request("/api/admin/reset", key).POST(HttpRequest.BodyPublishers.noBody()).build());
            assertEquals(401, r.status());
        }
        assertNull(calendar.whoHas(1, Slots.index("tuesday", "20:00")), "rejected requests changed nothing");
    }


    @Test
    void reserveReturns201WithTheBooking() throws Exception {
        Resp r = reserve(ALICE, 1, "Tuesday", "20:00", 1.5);
        assertEquals(201, r.status(), r.body());
        assertEquals(1, (int) r.json("$.room"));
        assertEquals("tuesday", r.json("$.day"));
        assertEquals("20:00", r.json("$.time"));
        assertEquals("21:30", r.json("$.endTime"));
        assertEquals(1.5, r.num("$.duration"));
        assertEquals(1.5, r.num("$.hoursLeft"));
    }

    @Test
    void reserveAcceptsNumbersAsStringsAndNumericIds() throws Exception {
        Resp r = post("/api/reservations",
                "{\"discordId\":12345,\"room\":\"2\",\"day\":\"wed\",\"time\":\"9:00\",\"duration\":\"0.5\"}");
        assertEquals(201, r.status(), r.body());
        assertEquals("wednesday", r.json("$.day"));
        assertEquals("09:00", r.json("$.time"));
    }

    @Test
    void everyBadFieldGetsA400WithTheRightCode() throws Exception {
        Object[][] cases = {
                {"{\"room\":1,\"day\":\"tuesday\",\"time\":\"20:00\",\"duration\":1}", "INVALID_DISCORD_ID"},
                {reserveJson("abc", 1, "tuesday", "20:00", 1), "INVALID_DISCORD_ID"},
                {reserveJson("-5", 1, "tuesday", "20:00", 1), "INVALID_DISCORD_ID"},
                {reserveJson("0", 1, "tuesday", "20:00", 1), "INVALID_DISCORD_ID"},
                {reserveJson("99999999999999999999", 1, "tuesday", "20:00", 1), "INVALID_DISCORD_ID"},
                {"{\"discordId\":1.5,\"room\":1,\"day\":\"tuesday\",\"time\":\"20:00\",\"duration\":1}", "INVALID_DISCORD_ID"},
                {"{\"discordId\":\"" + ALICE + "\",\"day\":\"tuesday\",\"time\":\"20:00\",\"duration\":1}", "INVALID_ROOM"},
                {reserveJson(ALICE, 0, "tuesday", "20:00", 1), "INVALID_ROOM"},
                {reserveJson(ALICE, 3, "tuesday", "20:00", 1), "INVALID_ROOM"},
                {reserveJson(ALICE, -1, "tuesday", "20:00", 1), "INVALID_ROOM"},
                {reserveJson(ALICE, 1.5, "tuesday", "20:00", 1), "INVALID_ROOM"},
                {reserveJson(ALICE, "\"one\"", "tuesday", "20:00", 1), "INVALID_ROOM"},
                {reserveJson(ALICE, "true", "tuesday", "20:00", 1), "INVALID_ROOM"},
                {reserveJson(ALICE, "null", "tuesday", "20:00", 1), "INVALID_ROOM"},
                {reserveJson(ALICE, 1, "funday", "20:00", 1), "INVALID_DAY"},
                {reserveJson(ALICE, 1, "", "20:00", 1), "INVALID_DAY"},
                {"{\"discordId\":\"" + ALICE + "\",\"room\":1,\"time\":\"20:00\",\"duration\":1}", "INVALID_DAY"},
                {reserveJson(ALICE, 1, "tuesday", "8pm", 1), "INVALID_TIME"},
                {reserveJson(ALICE, 1, "tuesday", "20:15", 1), "INVALID_TIME"},
                {reserveJson(ALICE, 1, "tuesday", "24:00", 1), "INVALID_TIME"},
                {reserveJson(ALICE, 1, "tuesday", "", 1), "INVALID_TIME"},
                {"{\"discordId\":\"" + ALICE + "\",\"room\":1,\"day\":\"tuesday\",\"duration\":1}", "INVALID_TIME"},
                {reserveJson(ALICE, 1, "tuesday", "20:00", 0), "INVALID_DURATION"},
                {reserveJson(ALICE, 1, "tuesday", "20:00", -1), "INVALID_DURATION"},
                {reserveJson(ALICE, 1, "tuesday", "20:00", 0.25), "INVALID_DURATION"},
                {reserveJson(ALICE, 1, "tuesday", "20:00", 3.5), "INVALID_DURATION"},
                {reserveJson(ALICE, 1, "tuesday", "20:00", 1e10), "INVALID_DURATION"},
                {reserveJson(ALICE, 1, "tuesday", "20:00", "\"lots\""), "INVALID_DURATION"},
                {reserveJson(ALICE, 1, "tuesday", "20:00", "true"), "INVALID_DURATION"},
                {"{\"discordId\":\"" + ALICE + "\",\"room\":1,\"day\":\"tuesday\",\"time\":\"20:00\"}", "INVALID_DURATION"},
                {reserveJson(ALICE, 1, "monday", "19:00", 1), "OUT_OF_WEEK"},
        };
        for (Object[] c : cases) {
            Resp r = post("/api/reservations", (String) c[0]);
            assertEquals(400, r.status(), c[0] + " -> " + r.body());
            assertEquals(c[1], r.error(), (String) c[0]);
            assertTrue(((String) r.json("$.message")).length() > 0);
        }
        for (Holder[] room : calendar.snapshot())
            for (Holder h : room)
                assertNull(h, "no bad request booked anything");
    }

    @Test
    void brokenRequestBodiesGet400Or415() throws Exception {
        for (String body : new String[] {"", "{", "not json", "[]", "[1,2]", "\"text\"", "42", "{\"discordId\":}"}) {
            Resp r = post("/api/reservations", body);
            assertEquals(400, r.status(), "body: " + body + " -> " + r.body());
        }
        Resp r = post("/api/reservations", "{}");
        assertEquals(400, r.status());
        assertEquals("INVALID_DISCORD_ID", r.error());

        r = send(request("/api/reservations", KEY).header("Content-Type", "text/plain")
                .POST(HttpRequest.BodyPublishers.ofString(reserveJson(ALICE, 1, "tuesday", "20:00", 1))).build());
        assertEquals(415, r.status());
    }

    @Test
    void unknownFieldsAreIgnored() throws Exception {
        Resp r = post("/api/reservations",
                "{\"discordId\":\"" + ALICE + "\",\"room\":1,\"day\":\"tuesday\",\"time\":\"20:00\",\"duration\":1,\"extra\":true}");
        assertEquals(201, r.status(), r.body());
    }

    @Test
    void wrongMethodGets405() throws Exception {
        assertEquals(405, get("/api/reservations").status());
        assertEquals(405, send(request("/api/schedule", KEY).DELETE().build()).status());
    }

    @Test
    void takenSlotGets409WithTheHolder() throws Exception {
        assertEquals(201, reserve(ALICE, 1, "tuesday", "20:00", 1).status());
        Resp r = reserve(BOB, 1, "tuesday", "20:30", 1);
        assertEquals(409, r.status());
        assertEquals("SLOT_TAKEN", r.error());
        assertEquals("user", r.json("$.details.holder.type"));
        assertEquals(ALICE, r.json("$.details.holder.discordId"), "64-bit id comes back exactly, as a string");
        assertEquals("20:30", r.json("$.details.time"));
    }

    @Test
    void outOfHoursGets409WithHoursLeft() throws Exception {
        assertEquals(201, reserve(ALICE, 1, "tuesday", "10:00", 2.5).status());
        Resp r = reserve(ALICE, 2, "tuesday", "10:00", 1);
        assertEquals(409, r.status());
        assertEquals("NOT_ENOUGH_HOURS", r.error());
        assertEquals(0.5, r.num("$.details.hoursLeft"));
    }

    @Test
    void pastSlotGets400() throws Exception {
        clock.setLocal("2026-12-09T12:10"); // wednesday
        Resp r = reserve(ALICE, 1, "tuesday", "20:00", 1);
        assertEquals(400, r.status());
        assertEquals("SLOT_IN_PAST", r.error());
        assertEquals(201, reserve(ALICE, 1, "wednesday", "12:00", 1).status(), "current slot is ok");
    }


    @Test
    void cancelFlow() throws Exception {
        reserve(ALICE, 1, "tuesday", "20:00", 2);
        String cancel = "{\"discordId\":\"" + ALICE + "\",\"room\":1,\"day\":\"tuesday\",\"time\":\"21:00\"}";
        Resp r = post("/api/reservations/cancel", cancel);
        assertEquals(200, r.status(), r.body());
        assertEquals(2.0, r.num("$.hoursLeft"));
        assertEquals("21:00", r.json("$.freed[0].time"));
        assertEquals(1.0, r.num("$.freed[0].duration"));

        r = post("/api/reservations/cancel", cancel);
        assertEquals(404, r.status());
        assertEquals("NO_BOOKING", r.error());

        r = post("/api/reservations/cancel", "{\"discordId\":\"" + BOB + "\",\"room\":1,\"day\":\"tuesday\",\"time\":\"20:00\"}");
        assertEquals(404, r.status(), "can't cancel someone else's booking");

        r = post("/api/reservations/cancel", "{\"discordId\":\"" + ALICE + "\",\"room\":5,\"day\":\"tuesday\",\"time\":\"20:00\"}");
        assertEquals(400, r.status());
        assertEquals("INVALID_ROOM", r.error());

        r = post("/api/reservations/cancel", "{\"room\":1,\"day\":\"tuesday\",\"time\":\"20:00\"}");
        assertEquals("INVALID_DISCORD_ID", r.error());
    }

    @Test
    void cancelAllFlow() throws Exception {
        reserve(ALICE, 1, "tuesday", "20:00", 1);
        reserve(ALICE, 2, "friday", "10:00", 1);
        Resp r = post("/api/reservations/cancel-all", "{\"discordId\":\"" + ALICE + "\"}");
        assertEquals(200, r.status());
        assertEquals(2, ((List<?>) r.json("$.freed")).size());
        assertEquals(3.0, r.num("$.hoursLeft"));

        r = post("/api/reservations/cancel-all", "{\"discordId\":\"" + ALICE + "\"}");
        assertEquals(200, r.status());
        assertEquals(0, ((List<?>) r.json("$.freed")).size(), "nothing left to cancel");

        assertEquals(400, post("/api/reservations/cancel-all", "{}").status());
    }


    @Test
    void whoHasFlow() throws Exception {
        Resp r = get("/api/whohas?room=1&day=tuesday&time=20:00");
        assertEquals(200, r.status());
        assertNull(r.json("$.holder"));

        reserve(ALICE, 1, "tuesday", "20:00", 1);
        r = get("/api/whohas?room=1&day=Tuesday&time=20:30");
        assertEquals(ALICE, r.json("$.holder.discordId"));
        assertEquals("20:30", r.json("$.time"));
    }

    @Test
    void whoHasRejectsBadParams() throws Exception {
        Map<String, String> cases = Map.of(
                "/api/whohas?day=tuesday&time=20:00", "INVALID_ROOM",
                "/api/whohas?room=abc&day=tuesday&time=20:00", "INVALID_ROOM",
                "/api/whohas?room=9&day=tuesday&time=20:00", "INVALID_ROOM",
                "/api/whohas?room=1&time=20:00", "INVALID_DAY",
                "/api/whohas?room=1&day=nope&time=20:00", "INVALID_DAY",
                "/api/whohas?room=1&day=tuesday", "INVALID_TIME",
                "/api/whohas?room=1&day=tuesday&time=20:10", "INVALID_TIME");
        for (Map.Entry<String, String> c : cases.entrySet()) {
            Resp r = get(c.getKey());
            assertEquals(400, r.status(), c.getKey());
            assertEquals(c.getValue(), r.error(), c.getKey());
        }
    }

    @Test
    void hoursFlow() throws Exception {
        Resp r = get("/api/users/" + ALICE + "/hours");
        assertEquals(200, r.status());
        assertEquals(3.0, r.num("$.hoursLeft"));
        assertEquals(ALICE, r.json("$.discordId"));

        reserve(ALICE, 1, "tuesday", "20:00", 2);
        r = get("/api/users/" + ALICE + "/hours");
        assertEquals(1.0, r.num("$.hoursLeft"));
        assertEquals(2.0, r.num("$.hoursUsed"));

        assertEquals(400, get("/api/users/abc/hours").status());
        assertEquals(400, get("/api/users/-1/hours").status());
        assertEquals(400, get("/api/users/99999999999999999999/hours").status());
    }

    @Test
    void scheduleShowsTheWholeWeek() throws Exception {
        reserve(ALICE, 1, "monday", "19:30", 1);
        post("/api/admin/close", "{\"room\":2,\"day\":\"monday\",\"time\":\"19:00\",\"duration\":0.5}");
        Resp r = get("/api/schedule");
        assertEquals(200, r.status());
        assertEquals("2026-12-07T19:30", r.json("$.weekStart"));
        assertEquals(0, (int) r.json("$.currentIndex"));
        assertEquals(336, (int) r.json("$.slotsPerWeek"));
        assertEquals(336, ((List<?>) r.json("$.rooms['1']")).size());
        assertEquals(336, ((List<?>) r.json("$.rooms['2']")).size());
        assertEquals(ALICE, r.json("$.rooms['1'][0].discordId"));
        assertEquals(ALICE, r.json("$.rooms['1'][1].discordId"), "1 hour = slots 0 and 1");
        assertNull(r.json("$.rooms['1'][2]"));
        assertEquals("closed", r.json("$.rooms['2'][335].type"));
    }


    @Test
    void recordDisplacesMembersAndUnrecordRemovesIt() throws Exception {
        reserve(ALICE, 1, "saturday", "14:00", 1);
        reserve(BOB, 2, "saturday", "14:30", 1);
        Resp r = post("/api/admin/record", "{\"day\":\"saturday\",\"time\":\"14:00\",\"duration\":1}");
        assertEquals(200, r.status(), r.body());
        List<Map<String, Object>> displaced = r.json("$.displaced");
        assertEquals(2, displaced.size());
        assertEquals(ALICE, displaced.get(0).get("discordId"));
        assertEquals(BOB, displaced.get(1).get("discordId"));
        assertEquals("14:30", displaced.get(1).get("time"));

        assertEquals(3.0, get("/api/users/" + ALICE + "/hours").num("$.hoursLeft"), "refunded");
        assertEquals("recording", get("/api/whohas?room=2&day=saturday&time=14:00").json("$.holder.type"));

        r = reserve(ALICE, 1, "saturday", "14:00", 1);
        assertEquals(409, r.status());
        assertEquals("recording", r.json("$.details.holder.type"));

        r = post("/api/admin/unrecord", "{\"day\":\"saturday\",\"time\":\"14:00\"}");
        assertEquals(200, r.status());
        assertEquals(2, ((List<?>) r.json("$.freed")).size());
        r = post("/api/admin/unrecord", "{\"day\":\"saturday\",\"time\":\"14:00\"}");
        assertEquals(404, r.status());
        assertEquals("NO_BLOCK", r.error());
    }

    @Test
    void closeAndUncloseOneRoom() throws Exception {
        Resp r = post("/api/admin/close", "{\"room\":1,\"day\":\"sunday\",\"time\":\"10:00\",\"duration\":4}");
        assertEquals(200, r.status(), r.body());
        assertEquals(0, ((List<?>) r.json("$.displaced")).size());
        assertEquals(409, reserve(ALICE, 1, "sunday", "12:00", 1).status());
        assertEquals(201, reserve(ALICE, 2, "sunday", "12:00", 1).status(), "room 2 still open");

        r = post("/api/admin/unclose", "{\"room\":1,\"day\":\"sunday\",\"time\":\"10:00\"}");
        assertEquals(200, r.status());
        assertEquals(201, reserve(BOB, 1, "sunday", "12:00", 1).status());
    }

    @Test
    void officerEndpointsValidateToo() throws Exception {
        Object[][] cases = {
                {"/api/admin/record", "{\"day\":\"saturday\",\"time\":\"14:00\",\"duration\":0}", "INVALID_DURATION"},
                {"/api/admin/record", "{\"day\":\"saturday\",\"time\":\"14:00\",\"duration\":168.5}", "INVALID_DURATION"},
                {"/api/admin/record", "{\"day\":\"saturday\",\"time\":\"14:00\"}", "INVALID_DURATION"},
                {"/api/admin/record", "{\"day\":\"saturday\",\"time\":\"14:10\",\"duration\":1}", "INVALID_TIME"},
                {"/api/admin/record", "{\"day\":\"monday\",\"time\":\"19:00\",\"duration\":1}", "OUT_OF_WEEK"},
                {"/api/admin/close", "{\"room\":3,\"day\":\"saturday\",\"time\":\"14:00\",\"duration\":1}", "INVALID_ROOM"},
                {"/api/admin/close", "{\"day\":\"saturday\",\"time\":\"14:00\",\"duration\":1}", "INVALID_ROOM"},
                {"/api/admin/unclose", "{\"room\":1,\"day\":\"xday\",\"time\":\"14:00\"}", "INVALID_DAY"},
                {"/api/admin/unrecord", "{\"day\":\"saturday\"}", "INVALID_TIME"},
        };
        for (Object[] c : cases) {
            Resp r = post((String) c[0], (String) c[1]);
            assertEquals(400, r.status(), c[0] + " " + c[1] + " -> " + r.body());
            assertEquals(c[2], r.error(), c[0] + " " + c[1]);
        }
    }

    @Test
    void resetClearsEverything() throws Exception {
        reserve(ALICE, 1, "tuesday", "20:00", 3);
        Resp r = send(request("/api/admin/reset", KEY).POST(HttpRequest.BodyPublishers.noBody()).build());
        assertEquals(200, r.status());
        assertEquals(3.0, get("/api/users/" + ALICE + "/hours").num("$.hoursLeft"));
    }


    List<Resp> fireTogether(List<HttpRequest> requests) {
        List<CompletableFuture<HttpResponse<String>>> futures = new ArrayList<>();
        for (HttpRequest req : requests)
            futures.add(http.sendAsync(req, HttpResponse.BodyHandlers.ofString()));
        List<Resp> out = new ArrayList<>();
        for (CompletableFuture<HttpResponse<String>> f : futures) {
            HttpResponse<String> r = f.join();
            out.add(new Resp(r.statusCode(), r.body()));
        }
        return out;
    }

    HttpRequest reserveRequest(String id, int room, String day, String time, double duration) {
        return request("/api/reservations", KEY).header("Content-Type", "application/json")
                .POST(HttpRequest.BodyPublishers.ofString(reserveJson(id, room, day, time, duration))).build();
    }

    @Test
    void thirtyPeopleBookingTheSameSlotOverHttpOnlyOneWins() throws Exception {
        for (int round = 0; round < 5; round++) {
            calendar.reset();
            List<HttpRequest> reqs = new ArrayList<>();
            for (int i = 0; i < 30; i++)
                reqs.add(reserveRequest(Long.toString(100000 + i), 1, "friday", "20:00", 2));
            List<Resp> results = fireTogether(reqs);
            long created = results.stream().filter(r -> r.status() == 201).count();
            long taken = results.stream().filter(r -> r.status() == 409 && "SLOT_TAKEN".equals(r.error())).count();
            assertEquals(1, created, "round " + round);
            assertEquals(29, taken, "round " + round);
        }
    }

    @Test
    void onePersonSendingManyBookingsAtOnceGetsExactlyThreeHours() throws Exception {
        List<HttpRequest> reqs = new ArrayList<>();
        String[] days = {"tuesday", "wednesday", "thursday"};
        for (int i = 0; i < 12; i++)
            reqs.add(reserveRequest(ALICE, 1 + i % 2, days[i % 3], String.format("%02d:00", 8 + i), 0.5));
        List<Resp> results = fireTogether(reqs);
        assertEquals(6, results.stream().filter(r -> r.status() == 201).count());
        assertEquals(6, results.stream().filter(r -> "NOT_ENOUGH_HOURS".equals(r.status() == 409 ? r.error() : null)).count());
        assertEquals(0.0, get("/api/users/" + ALICE + "/hours").num("$.hoursLeft"));
    }

    @Test
    void doubleClickCancelOnlyRefundsOnce() throws Exception {
        reserve(ALICE, 1, "tuesday", "20:00", 2);
        List<HttpRequest> reqs = new ArrayList<>();
        for (int i = 0; i < 10; i++)
            reqs.add(request("/api/reservations/cancel", KEY).header("Content-Type", "application/json")
                    .POST(HttpRequest.BodyPublishers.ofString(
                            "{\"discordId\":\"" + ALICE + "\",\"room\":1,\"day\":\"tuesday\",\"time\":\"20:00\"}")).build());
        List<Resp> results = fireTogether(reqs);
        assertEquals(1, results.stream().filter(r -> r.status() == 200).count());
        assertEquals(9, results.stream().filter(r -> r.status() == 404).count());
        assertEquals(3.0, get("/api/users/" + ALICE + "/hours").num("$.hoursLeft"));
    }
}
