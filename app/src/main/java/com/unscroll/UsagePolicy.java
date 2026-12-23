package com.unscroll;

/** Pure policy, independent of Android. Durations use monotonic milliseconds. */
public final class UsagePolicy {
    public static final long MINUTE = 60000L;
    public final Session session = new Session();
    public long total;
    public boolean dailyWarned;
    private int reminderStage;
    private long extendedStop;

    boolean continuousReached(Rules rules) {
        return session.used >= (extendedStop > 0 ? extendedStop : rules.stop);
    }

    void extendContinuous() {
        session.blockedUntil = 0;
        extendedStop = session.used + 15 * MINUTE;
    }
    public String day = "";

    public static final class Rules {
        public boolean continuous = true, daily;
        public long warn = 15 * MINUTE, stop = 20 * MINUTE, rest = 5 * MINUTE;
        public long dailyWarn = 45 * MINUTE, dailyStop = 60 * MINUTE;
    }
    public enum Kind { NONE, USE_NOTICE, USE_COUNTDOWN, USE_EXIT, CONTINUOUS_REMINDER, DAILY_REMINDER, CONTINUOUS_BLOCK, DAILY_BLOCK, GLOBAL_REMINDER, GLOBAL_BLOCK }
    public static final class Result {
        public final Kind kind;
        public final int minutes;
        public final long counted;
        Result(Kind kind, int minutes, long counted) {
            this.kind = kind; this.minutes = minutes; this.counted = counted;
        }
        public boolean blocked() {return kind == Kind.GLOBAL_BLOCK || kind == Kind.CONTINUOUS_BLOCK || kind == Kind.DAILY_BLOCK;}
    }

    public void day(String next, long storedTotal, boolean storedWarned) {
        if (!day.equals(next)) {
            day = next; total = storedTotal; dailyWarned = storedWarned;
        }
    }

    public Result advance(long now, long delta, boolean active, Rules rules) {
        return advance(now, delta, delta, active, rules);
    }

    public Result advance(long now, long delta, long dailyDelta, boolean active, Rules rules) {
        if (!rules.continuous) session.blockedUntil = 0;
        if (session.blockedUntil > 0 && now >= session.blockedUntil) {
            session.blockedUntil = 0; resetContinuous();
        }
        if (!active) {
            resetContinuous();
            return new Result(Kind.NONE, 0, 0);
        }
        if (rules.daily && total >= rules.dailyStop) return new Result(Kind.DAILY_BLOCK, 0, 0);
        if (rules.continuous && now < session.blockedUntil) return new Result(Kind.CONTINUOUS_BLOCK, 0, 0);
        long counted = Math.max(0, delta);
        total += Math.max(0, Math.min(counted, dailyDelta));
        session.used += counted;
        boolean dailyReminder = rules.daily && !dailyWarned && total >= rules.dailyWarn;
        boolean continuousReminder = rules.continuous && !session.warned && session.used >= rules.warn;
        if (dailyReminder) dailyWarned = true;
        if (continuousReminder) session.warned = true;
        if (rules.daily && total >= rules.dailyStop) return new Result(Kind.DAILY_BLOCK, 0, counted);
        if (rules.continuous && continuousReached(rules)) {
            session.blockedUntil = now + rules.rest;
            return new Result(Kind.CONTINUOUS_BLOCK, 0, counted);
        }
        int minutes = (int) (session.used / MINUTE);
        int stage = minutes >= 180 ? 3 : minutes >= 60 ? 2 : minutes >= 30 ? 1 : 0;
        if (stage > reminderStage) {
            reminderStage = stage;
            Kind kind = stage == 3 ? Kind.USE_EXIT : stage == 2 ? Kind.USE_COUNTDOWN : Kind.USE_NOTICE;
            if (stage > 1 || (!dailyReminder && !continuousReminder)) {
                return new Result(kind, minutes, counted);
            }
        }
        if (dailyReminder) return new Result(Kind.DAILY_REMINDER, minutes, counted);
        if (continuousReminder) return new Result(Kind.CONTINUOUS_REMINDER, minutes, counted);
        return new Result(Kind.NONE, 0, counted);
    }

    public void resetContinuous() {
        extendedStop = 0;
        session.used = 0; session.warned = false; session.awaySince = -1; reminderStage = 0;
    }
}
