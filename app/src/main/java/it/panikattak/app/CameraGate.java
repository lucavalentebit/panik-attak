package it.panikattak.app;

import android.content.Context;

/** A live camera challenge keeps its original deadline even if the plan changes. */
final class CameraGate {
    static void remember(Context c, String routine, long start, long end) {
        var prefs = Store.prefs(c);
        String startKey = Store.key(routine, "cameraStart");
        if (prefs.getLong(startKey, -1) == start) return;
        prefs.edit().putLong(startKey, start).putLong(Store.key(routine, "cameraEnd"), end).apply();
    }

    static long recallDeadline(Context c, String routine, long at) {
        for (var entry : AlarmQueue.read(c)) {
            if (!entry.test && entry.at == at && entry.routine.equals(routine)) {
                long end = entry.end > 0 ? entry.end : Store.plan(c, routine).end(entry.start);
                var prefs = Store.prefs(c);
                if (prefs.getLong(Store.key(routine, "cameraStart"), -1) == entry.start) {
                    end = Math.max(end, prefs.getLong(Store.key(routine, "cameraEnd"), 0));
                }
                return end;
            }
        }
        return 0;
    }

    static long deadline(Context c, String routine) {
        long end = Store.prefs(c).getLong(Store.key(routine, "cameraEnd"), 0);
        for (var entry : AlarmQueue.read(c)) {
            if (!entry.test && entry.routine.equals(routine) && Puzzle.decode(entry.puzzle).type == Puzzle.CAMERA) {
                long recallEnd = entry.end > 0 ? entry.end : Store.plan(c, routine).end(entry.start);
                end = Math.max(end, recallEnd);
            }
        }
        return end;
    }

    static boolean locked(Context c, String routine) {
        return System.currentTimeMillis() < deadline(c, routine);
    }

    static boolean available(Context c){
        return c.getPackageManager().hasSystemFeature(android.content.pm.PackageManager.FEATURE_CAMERA_ANY)
                &&c.checkSelfPermission(android.Manifest.permission.CAMERA)==android.content.pm.PackageManager.PERMISSION_GRANTED;
    }

    static boolean usesCamera(Plan plan) {
        if(plan.puzzleType==Puzzle.CAMERA)return true;
        return plan.statePuzzles.containsValue(Puzzle.CAMERA);
    }

    static boolean introducesCamera(Plan before,Plan after) {
        if(after.puzzleType==Puzzle.CAMERA&&before.puzzleType!=Puzzle.CAMERA)return true;
        for(var choice:after.statePuzzles.entrySet()){
            if(choice.getValue()==Puzzle.CAMERA
                    &&before.statePuzzles.getOrDefault(choice.getKey(),before.puzzleType)!=Puzzle.CAMERA)return true;
        }
        return false;
    }

    static boolean introducesMath(Plan before, Plan after) {
        if (before.puzzleType != Puzzle.MATH && after.puzzleType == Puzzle.MATH) return true;
        for (String state : after.states()) {
            int oldType = before.statePuzzles.getOrDefault(state, before.puzzleType);
            int newType = after.statePuzzles.getOrDefault(state, after.puzzleType);
            if (oldType != Puzzle.MATH && newType == Puzzle.MATH) return true;
        }
        for (int phase = 0; phase < after.phaseCount(); phase++) {
            if (after.puzzleFor(phase) != Puzzle.MATH) continue;
            for (int old = 0; old < before.phaseCount(); old++) {
                if (after.intervalIds[phase].equals(before.intervalIds[old]) && before.puzzleFor(old) != Puzzle.MATH) return true;
            }
        }
        return false;
    }

    static boolean accepts(Context c, String routine, Puzzle puzzle, String answer) {
        return !locked(c, routine) || (puzzle.type == Puzzle.CAMERA && puzzle.solution().equals(answer));
    }
}
