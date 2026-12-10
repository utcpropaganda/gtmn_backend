package com.gtmn_scheduler.gtmn_scheduler;

import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

import org.springframework.http.HttpStatus;

import com.fasterxml.jackson.annotation.JsonIgnoreProperties;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

/**
 * rest api used by discord bot and future website!
 *
 * times are 24-hour "HH:mm" on the hour or half hour, days are "monday".."sunday",
 * durations are hours in 0.5 steps, Discord IDs are strings. 
 * errors come back as {"error": CODE, "message": "...", "details": {...}} with a 4xx status (see ErrorCode)
 * everything except /api/healthcheck needs the X-Api-Key header.
 */
@RestController
@RequestMapping("/api")
public class ApiController {
    /** Officer blocks can cover up to the whole week. */
    private static final double MAX_BLOCK_HOURS = Slots.SLOTS_PER_WEEK / 2.0;

    private final Calendar calendar;

    public ApiController(Calendar calendar) {
        this.calendar = calendar;
    }

    @JsonIgnoreProperties(ignoreUnknown = true)
    public record ReserveRequest(Object discordId, Object room, Object day, Object time, Object duration) {}
    @JsonIgnoreProperties(ignoreUnknown = true)
    public record CancelRequest(Object discordId, Object room, Object day, Object time) {}
    @JsonIgnoreProperties(ignoreUnknown = true)
    public record CancelAllRequest(Object discordId) {}
    @JsonIgnoreProperties(ignoreUnknown = true)
    public record RecordRequest(Object day, Object time, Object duration) {}
    @JsonIgnoreProperties(ignoreUnknown = true)
    public record UnrecordRequest(Object day, Object time) {}
    @JsonIgnoreProperties(ignoreUnknown = true)
    public record CloseRequest(Object room, Object day, Object time, Object duration) {}
    @JsonIgnoreProperties(ignoreUnknown = true)
    public record UncloseRequest(Object room, Object day, Object time) {}

    @GetMapping("/healthcheck")
    public String checkHealth() {
        return "OK";
    }

    // members

    @PostMapping("/reservations")
    public ResponseEntity<Map<String, Object>> reserve(@RequestBody ReserveRequest req) {
        long id = Params.discordId(req.discordId());
        int room = Params.room(req.room());
        int start = Slots.index(Params.text(req.day()), Params.text(req.time()));
        int halfHours = Slots.halfHours(Params.hours(req.duration()), Calendar.MAX_MEMBER_HOURS);
        Calendar.ReserveResult r = calendar.reserve(id, room, start, halfHours);

        Map<String, Object> body = new LinkedHashMap<>();
        body.put("room", r.room());
        body.put("day", Slots.dayName(r.startIndex()));
        body.put("time", Slots.timeOf(r.startIndex()));
        body.put("endTime", Slots.timeOf((r.startIndex() + r.halfHours()) % Slots.SLOTS_PER_WEEK));
        body.put("duration", r.halfHours() / 2.0);
        body.put("hoursLeft", r.halfHoursLeft() / 2.0);
        return ResponseEntity.status(HttpStatus.CREATED).body(body);
    }

    @PostMapping("/reservations/cancel")
    public Map<String, Object> cancel(@RequestBody CancelRequest req) {
        long id = Params.discordId(req.discordId());
        int room = Params.room(req.room());
        int start = Slots.index(Params.text(req.day()), Params.text(req.time()));
        return cancelBody(calendar.cancel(id, room, start));
    }

    @PostMapping("/reservations/cancel-all")
    public Map<String, Object> cancelAll(@RequestBody CancelAllRequest req) {
        long id = Params.discordId(req.discordId());
        return cancelBody(calendar.cancelAll(id));
    }

    @GetMapping("/whohas")
    public Map<String, Object> whoHas(@RequestParam(required = false) String room,
                                      @RequestParam(required = false) String day,
                                      @RequestParam(required = false) String time) {
        int r = Params.room(room);
        int index = Slots.index(day, time);
        Holder h = calendar.whoHas(r, index);
        Map<String, Object> body = new LinkedHashMap<>();
        body.put("room", r);
        body.put("day", Slots.dayName(index));
        body.put("time", Slots.timeOf(index));
        body.put("holder", h == null ? null : h.toJson());
        return body;
    }

    @GetMapping("/users/{discordId}/hours")
    public Map<String, Object> hours(@PathVariable String discordId) {
        long id = Params.discordId(discordId);
        int left = calendar.halfHoursLeft(id);
        Map<String, Object> body = new LinkedHashMap<>();
        body.put("discordId", Long.toString(id));
        body.put("hoursLeft", left / 2.0);
        body.put("hoursUsed", (Calendar.MAX_MEMBER_HALF_HOURS - left) / 2.0);
        return body;
    }

    @GetMapping("/schedule")
    public Map<String, Object> schedule() {
        Holder[][] slots = calendar.snapshot();
        Map<String, Object> rooms = new LinkedHashMap<>();
        for (int r = 0; r < slots.length; r++) {
            List<Object> list = new ArrayList<>(slots[r].length);
            for (Holder h : slots[r])
                list.add(h == null ? null : h.toJson());
            rooms.put(Integer.toString(r + 1), list);
        }
        Map<String, Object> body = new LinkedHashMap<>();
        body.put("weekStart", calendar.getWeekStart().toString());
        body.put("currentIndex", calendar.currentIndex());
        body.put("slotMinutes", 30);
        body.put("slotsPerWeek", Slots.SLOTS_PER_WEEK);
        body.put("rooms", rooms);
        return body;
    }

    // officers
    // bot only calls these for members with the officer role.

    @PostMapping("/admin/record")
    public Map<String, Object> record(@RequestBody RecordRequest req) {
        int start = Slots.index(Params.text(req.day()), Params.text(req.time()));
        int halfHours = Slots.halfHours(Params.hours(req.duration()), MAX_BLOCK_HOURS);
        return blockBody(calendar.block(Holder.Type.RECORDING, List.of(1, 2), start, halfHours));
    }

    @PostMapping("/admin/unrecord")
    public Map<String, Object> unrecord(@RequestBody UnrecordRequest req) {
        int start = Slots.index(Params.text(req.day()), Params.text(req.time()));
        return Map.of("freed", rangesJson(calendar.unblock(Holder.Type.RECORDING, List.of(1, 2), start)));
    }

    @PostMapping("/admin/close")
    public Map<String, Object> close(@RequestBody CloseRequest req) {
        int room = Params.room(req.room());
        int start = Slots.index(Params.text(req.day()), Params.text(req.time()));
        int halfHours = Slots.halfHours(Params.hours(req.duration()), MAX_BLOCK_HOURS);
        return blockBody(calendar.block(Holder.Type.CLOSED, List.of(room), start, halfHours));
    }

    @PostMapping("/admin/unclose")
    public Map<String, Object> unclose(@RequestBody UncloseRequest req) {
        int room = Params.room(req.room());
        int start = Slots.index(Params.text(req.day()), Params.text(req.time()));
        return Map.of("freed", rangesJson(calendar.unblock(Holder.Type.CLOSED, List.of(room), start)));
    }

    @PostMapping("/admin/reset")
    public Map<String, Object> reset() {
        calendar.reset();
        return Map.of("status", "reset");
    }

    // JSON helpers

    private static Map<String, Object> cancelBody(Calendar.CancelResult r) {
        Map<String, Object> body = new LinkedHashMap<>();
        body.put("freed", rangesJson(r.freed()));
        body.put("hoursLeft", r.halfHoursLeft() / 2.0);
        return body;
    }

    private static Map<String, Object> blockBody(Calendar.BlockResult r) {
        List<Object> displaced = new ArrayList<>();
        for (Calendar.Displaced d : r.displaced()) {
            Map<String, Object> m = new LinkedHashMap<>();
            m.put("discordId", Long.toString(d.discordId()));
            m.put("room", d.room());
            m.put("day", Slots.dayName(d.startIndex()));
            m.put("time", Slots.timeOf(d.startIndex()));
            m.put("duration", d.halfHours() / 2.0);
            displaced.add(m);
        }
        return Map.of("displaced", displaced);
    }

    private static List<Object> rangesJson(List<Calendar.Range> ranges) {
        List<Object> out = new ArrayList<>();
        for (Calendar.Range range : ranges) {
            Map<String, Object> m = new LinkedHashMap<>();
            m.put("room", range.room());
            m.put("day", Slots.dayName(range.startIndex()));
            m.put("time", Slots.timeOf(range.startIndex()));
            m.put("duration", range.halfHours() / 2.0);
            out.add(m);
        }
        return out;
    }
}
