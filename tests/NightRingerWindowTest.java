package it.panikattak.app;

import java.time.LocalDate;
import java.time.LocalTime;
import java.time.ZoneId;
import java.util.Arrays;
import java.util.List;

public class NightRingerWindowTest {
    private static final ZoneId ROME = ZoneId.of("Europe/Rome");
    private static final LocalDate DATE = LocalDate.of(2026, 11, 30);
    private static int checks;

    private static long at(int hour, int minute) {
        return DATE.atTime(LocalTime.of(hour, minute)).atZone(ROME).toInstant().toEpochMilli();
    }

    private static void check(long actual, long expected, String message) {
        checks++;
        if (actual != expected) throw new AssertionError(message + ": " + actual + " vs " + expected);
    }

    public static void main(String[] args) {
        long start = at(7, 30);
        var primary = new NightRingerWindow.Run("work", start, at(9, 30));
        List<NightRingerWindow.Run> runs = Arrays.asList(primary);
        check(NightRingerWindow.restoreAt(runs), at(9, 40), "ten minutes after the scheduled end");
        check(NightRingerWindow.restoreAt(NightRingerWindow.finished(runs, "work", start, at(8, 37))),
                at(8, 47), "ten minutes after an early unlock");
        check(NightRingerWindow.restoreAt(NightRingerWindow.finished(runs, "work", start, at(9, 34))),
                at(9, 40), "a late unlock keeps the scheduled deadline");
        check(NightRingerWindow.restoreAt(NightRingerWindow.finished(runs, "work", start - 60_000, at(8, 37))),
                at(9, 40), "a stale occurrence cannot change the deadline");
        var later = new NightRingerWindow.Run("later", at(8, 0), at(9, 0));
        var multiple = Arrays.asList(primary, later);
        multiple = NightRingerWindow.finished(multiple, "work", start, at(8, 37));
        check(NightRingerWindow.restoreAt(multiple), at(9, 10), "another routine is still scheduled");
        multiple = NightRingerWindow.finished(multiple, "later", later.start(), at(8, 40));
        check(NightRingerWindow.restoreAt(multiple), at(8, 50), "restore after the last early unlock");
        System.out.println("PASS: " + checks + " ringer restoration checks.");
    }
}
