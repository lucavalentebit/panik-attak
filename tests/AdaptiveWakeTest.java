package it.panikattak.app;

import java.time.LocalDate;
import java.time.ZoneId;
import java.util.ArrayList;
import java.util.List;

public class AdaptiveWakeTest {
    private static final ZoneId ROME = ZoneId.of("Europe/Rome");
    private static final LocalDate TODAY = LocalDate.of(2026, 11, 29);
    private static int checks;

    private static void check(boolean condition, String message) {
        checks++;
        if (!condition) throw new AssertionError(message);
    }

    private static HabitStats.Event event(String routine, long at, String kind, long delay, int type) {
        var event = new HabitStats.Event();
        event.routine = routine;
        event.session = routine + ":" + at;
        event.start = at;
        event.scheduled = at;
        event.zone = ROME.getId();
        event.boot = "1";
        event.phase = Plan.PANIC;
        event.type = type;
        event.kind = kind;
        event.wall = at + delay;
        event.elapsed = 300_000L + delay;
        return event;
    }

    private static void recall(List<HabitStats.Event> events, String routine, int daysAgo, int minute,
                               String outcome, long delay, int type) {
        long at = TODAY.minusDays(daysAgo).atTime(7, minute).atZone(ROME).toInstant().toEpochMilli();
        events.add(event(routine, at, "delivered", 0, type));
        events.add(event(routine, at, outcome, delay, type));
    }

    private static long recommendation(List<HabitStats.Event> events, String routine) {
        return AdaptiveWake.recommendations(events, TODAY, ROME).getOrDefault(routine, 0L);
    }

    public static void main(String[] args) {
        List<HabitStats.Event> events = new ArrayList<>();
        recall(events, "work", 5, 40, "superseded", 60_000L, Puzzle.MATH);
        recall(events, "work", 4, 40, "dismissed", 90_000L, Puzzle.MATH);
        recall(events, "work", 3, 40, "stop", 95_000L, Puzzle.MATH);
        check(recommendation(events, "work") == 0, "three days are insufficient");
        recall(events, "work", 3, 41, "superseded", 60_000L, Puzzle.MATH);
        recall(events, "work", 0, 40, "superseded", 60_000L, Puzzle.MATH);
        recall(events, "work", 2, 40, "superseded", 60_000L, Puzzle.CAMERA);
        recall(events, "work", 1, 40, "interrupted", 60_000L, Puzzle.MATH);
        recall(events, "other", 1, 40, "dismissed", 60_000L, Puzzle.MATH);
        recall(events, "work", 1, 15, "dismissed", 60_000L, Puzzle.MATH);
        check(recommendation(events, "work") == 0, "exclude duplicate, current, camera, interrupted and unrelated evidence");
        recall(events, "work", 6, 40, "dismissed", 60_000L, Puzzle.MATH);
        check(recommendation(events, "work") == (1L << 15), "three of four days trigger only the difficult half-hour");
        check(recommendation(events, "other") == 0, "routines remain independent");
        check(AdaptiveWake.recommendations(events, TODAY, ZoneId.of("UTC")).isEmpty(), "travel does not reuse a different clock");
        recall(events, "work", 7, 40, "dismissed", 10_000L, Puzzle.MATH);
        check(recommendation(events, "work") == (1L << 15), "three of five reaches sixty percent");
        recall(events, "work", 8, 40, "dismissed", 10_000L, Puzzle.MATH);
        check(recommendation(events, "work") == 0, "three of six does not cross the threshold");
        check(AdaptiveWake.recommendations(events, TODAY.plusDays(45), ROME).isEmpty(), "old evidence expires");
        System.out.println("PASS: " + checks + " adaptive wake checks.");
    }
}
