package it.panikattak.app;

import java.time.Instant;
import java.time.LocalDate;
import java.time.ZoneId;
import java.util.Comparator;
import java.util.HashMap;
import java.util.List;
import java.util.Map;

/** Uses the first comparable math recall per routine, day and half-hour. */
final class AdaptiveWake {
    static final int LOOKBACK_DAYS = 42;
    private static final long SLOW_MS = 90_000L;

    private record Recall(String session, long at) {}
    private record Sample(String routine, LocalDate date, int bucket) {}
    private static final class Evidence {
        int days;
        int difficult;
    }

    static int bucket(long at, ZoneId zone) {
        var time = Instant.ofEpochMilli(at).atZone(zone);
        return time.getHour() * 2 + time.getMinute() / 30;
    }

    static Map<String, Long> recommendations(List<HabitStats.Event> events, LocalDate target, ZoneId zone) {
        var deliveries = new HashMap<Sample, HabitStats.Event>();
        var outcomes = new HashMap<Recall, HabitStats.Event>();
        LocalDate from = target.minusDays(LOOKBACK_DAYS);
        for (var event : events) {
            if (!event.covered || !event.zone.equals(zone.getId())) continue;
            if (event.kind.equals("delivered") && event.phase == Plan.PANIC
                    && event.type == Puzzle.MATH && event.purpose.equals("recall")) {
                LocalDate date = Instant.ofEpochMilli(event.scheduled).atZone(zone).toLocalDate();
                if (date.isBefore(from) || !date.isBefore(target)) continue;
                var sample = new Sample(event.routine, date, bucket(event.scheduled, zone));
                deliveries.merge(sample, event, (a, b) -> a.scheduled <= b.scheduled ? a : b);
            } else if (event.kind.equals("superseded") || event.kind.equals("dismissed") || event.kind.equals("stop")) {
                outcomes.merge(new Recall(event.session, event.scheduled), event,
                        (a, b) -> a.wall <= b.wall ? a : b);
            }
        }

        var byRoutine = new HashMap<String, Map<Integer, Evidence>>();
        var samples = deliveries.entrySet().stream()
                .sorted(Map.Entry.comparingByKey(Comparator.comparing(Sample::date).reversed())).collect(java.util.stream.Collectors.toList());
        for (var item : samples) {
            Sample sample = item.getKey();
            HabitStats.Event delivery = item.getValue();
            HabitStats.Event outcome = outcomes.get(new Recall(delivery.session, delivery.scheduled));
            if (outcome == null || delivery.boot.isEmpty() || !delivery.boot.equals(outcome.boot)) continue;
            long delay = outcome.elapsed - delivery.elapsed;
            if (delay < 0 || Math.abs(outcome.wall - delivery.wall - delay) > 2_000L) continue;
            Evidence evidence = byRoutine.computeIfAbsent(sample.routine, key -> new HashMap<>())
                    .computeIfAbsent(sample.bucket, key -> new Evidence());
            if (evidence.days == 8) continue;
            evidence.days++;
            if (outcome.kind.equals("superseded") || delay >= SLOW_MS) evidence.difficult++;
        }
        var result = new HashMap<String, Long>();
        byRoutine.forEach((routine, buckets) -> buckets.forEach((bucket, evidence) -> {
            if (evidence.days >= 4 && evidence.difficult >= 3 && evidence.difficult * 5 >= evidence.days * 3) {
                result.merge(routine, 1L << bucket, (a, b) -> a | b);
            }
        }));
        return result;
    }
}
