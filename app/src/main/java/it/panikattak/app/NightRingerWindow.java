package it.panikattak.app;

import java.util.ArrayList;
import java.util.List;

final class NightRingerWindow {
    static final long RESTORE_DELAY = 10 * 60_000L;
    record Run(String routine, long start, long end) {}

    static List<Run> finished(List<Run> runs, String routine, long start, long now) {
        List<Run> updated = new ArrayList<>(runs.size());
        for (Run run : runs) {
            if (run.routine.equals(routine) && (start == 0 || start == run.start) && now < run.end) {
                updated.add(new Run(run.routine, run.start, now));
            } else {
                updated.add(run);
            }
        }
        return updated;
    }

    static long restoreAt(List<Run> runs) {
        return runs.stream().mapToLong(Run::end).max().orElseThrow(IllegalArgumentException::new) + RESTORE_DELAY;
    }
}
