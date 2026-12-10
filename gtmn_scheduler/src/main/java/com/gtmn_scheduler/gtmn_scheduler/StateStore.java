package com.gtmn_scheduler.gtmn_scheduler;

import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.AtomicMoveNotSupportedException;
import java.nio.file.Files;
import java.nio.file.NoSuchFileException;
import java.nio.file.Path;
import java.nio.file.StandardCopyOption;
import java.time.LocalDateTime;
import java.util.ArrayList;
import java.util.List;
import java.util.Optional;

/**
 * format
 * <pre>
 * gtmn-state v1
 * week 2026-12-07T19:30
 * slot &lt;room&gt; &lt;index&gt; U &lt;discordId&gt;  (member booking)
 * slot &lt;room&gt; &lt;index&gt; R                    (recording)
 * slot &lt;room&gt; &lt;index&gt; C                    (closed)
 * </pre>
 */
public class StateStore {
    private static final System.Logger LOG = System.getLogger(StateStore.class.getName());
    private static final String HEADER = "gtmn-state v1";

    public record State(LocalDateTime weekStart, Holder[][] slots) {}

    private final Path path;
    private final int rooms;

    public StateStore(Path path, int rooms) {
        this.path = path;
        this.rooms = rooms;
    }

    public Path getPath() {
        return path;
    }

    public void save(LocalDateTime weekStart, Holder[][] slots) {
        StringBuilder sb = new StringBuilder(HEADER).append('\n');
        sb.append("week ").append(weekStart).append('\n');
        for (int r = 0; r < slots.length; r++) {
            for (int i = 0; i < slots[r].length; i++) {
                Holder h = slots[r][i];
                if (h == null)
                    continue;
                sb.append("slot ").append(r + 1).append(' ').append(i).append(' ');
                switch (h.type()) {
                    case USER -> sb.append("U ").append(h.discordId());
                    case RECORDING -> sb.append('R');
                    case CLOSED -> sb.append('C');
                }
                sb.append('\n');
            }
        }
        try {
            Path dir = path.toAbsolutePath().getParent();
            if (dir != null)
                Files.createDirectories(dir);
            Path tmp = path.resolveSibling(path.getFileName() + ".tmp");
            Files.writeString(tmp, sb.toString(), StandardCharsets.UTF_8);
            try {
                Files.move(tmp, path, StandardCopyOption.REPLACE_EXISTING, StandardCopyOption.ATOMIC_MOVE);
            } catch (AtomicMoveNotSupportedException e) {
                Files.move(tmp, path, StandardCopyOption.REPLACE_EXISTING);
            }
        } catch (IOException e) {
            LOG.log(System.Logger.Level.ERROR, "calendar state " + path + " is corrupt (" + e + "), starting empty;"
                    + " the bad file was kept as " + path.getFileName() + ".corrupt");
        }
    }

    public Optional<State> load() {
        List<String> lines;
        try {
            lines = Files.readAllLines(path, StandardCharsets.UTF_8);
        } catch (NoSuchFileException e) {
            return Optional.empty();
        } catch (IOException e) {
            LOG.log(System.Logger.Level.ERROR, "could not read calendar state " + path, e);
            return Optional.empty();
        }
        try {
            return Optional.of(parse(lines));
        } catch (RuntimeException e) {
            LOG.log(System.Logger.Level.ERROR, "calendar state " + path + " is corrupt, starting empty", e);
            try {
                Files.copy(path, path.resolveSibling(path.getFileName() + ".corrupt"), StandardCopyOption.REPLACE_EXISTING);
            } catch (IOException ignored) {
                // best effort lol
            }
            return Optional.empty();
        }
    }

    private State parse(List<String> rawLines) {
        List<String> lines = new ArrayList<>();
        for (String l : rawLines)
            if (!l.isBlank())
                lines.add(l.trim());
        if (lines.size() < 2 || !lines.get(0).equals(HEADER))
            throw new IllegalArgumentException("missing header");
        String[] week = lines.get(1).split(" ");
        if (week.length != 2 || !week[0].equals("week"))
            throw new IllegalArgumentException("missing week line");
        LocalDateTime weekStart = LocalDateTime.parse(week[1]);
        Holder[][] slots = new Holder[rooms][Slots.SLOTS_PER_WEEK];
        for (String line : lines.subList(2, lines.size())) {
            String[] p = line.split(" ");
            if (p.length < 4 || !p[0].equals("slot"))
                throw new IllegalArgumentException("bad line: " + line);
            int room = Integer.parseInt(p[1]);
            int index = Integer.parseInt(p[2]);
            if (room < 1 || room > rooms || index < 0 || index >= Slots.SLOTS_PER_WEEK)
                throw new IllegalArgumentException("slot out of range: " + line);
            Holder h = switch (p[3]) {
                case "U" -> {
                    if (p.length != 5)
                        throw new IllegalArgumentException("bad user line: " + line);
                    yield Holder.user(Long.parseLong(p[4]));
                }
                case "R" -> Holder.RECORDING;
                case "C" -> Holder.CLOSED;
                default -> throw new IllegalArgumentException("bad holder: " + line);
            };
            slots[room - 1][index] = h;
        }
        return new State(weekStart, slots);
    }
}
