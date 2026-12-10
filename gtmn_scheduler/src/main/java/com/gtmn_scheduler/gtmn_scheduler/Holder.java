package com.gtmn_scheduler.gtmn_scheduler;

import java.util.LinkedHashMap;
import java.util.Map;

/**
 * who currently holds a slot, a recording block or closed room
 * Holder
 * @param type
 * @param discordId
 */
public record Holder(Type type, long discordId) {
    public enum Type { USER, RECORDING, CLOSED }

    public static final Holder RECORDING = new Holder(Type.RECORDING, 0);
    public static final Holder CLOSED = new Holder(Type.CLOSED, 0);

    public static Holder user(long discordId) {
        return new Holder(Type.USER, discordId);
    }

    public static Holder block(Type type) {
        return switch (type) {
            case RECORDING -> RECORDING;
            case CLOSED -> CLOSED;
            case USER -> throw new IllegalArgumentException("USER is not a block type");
        };
    }

    public boolean isUser(long id) {
        return type == Type.USER && discordId == id;
    }

    // {"type":"user","discordId":"123"} or {"type":"recording"} / {"type":"closed"}
    public Map<String, Object> toJson() {
        Map<String, Object> m = new LinkedHashMap<>();
        m.put("type", type.name().toLowerCase(java.util.Locale.ROOT));
        if (type == Type.USER)
            m.put("discordId", Long.toString(discordId)); // string: JS can't hold 64-bit ints exactly
        return m;
    }
}
