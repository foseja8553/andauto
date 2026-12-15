package com.torquescope;

/** One secondary request per pedal sample. Oldest deadline wins on slow links. */
final class PollSchedule {
    private long speedDue, rpmDue, baroDue, gearDue;
    private boolean gearSeen;
    private long mapDue = Long.MAX_VALUE;

    int next(long now) {
        long due = Math.min(Math.min(speedDue, rpmDue), Math.min(baroDue, mapDue));
        due = Math.min(due, gearDue);
        if (due > now) return 0;
        if (due == speedDue) return 0x0d;
        if (due == rpmDue) return 0x0c;
        if (due == baroDue) return 0x33;
        return due == mapDue ? 0x0b : 0xa4;
    }

    void completed(int pid, long now, int value) {
        switch (pid) {
            case 0xa4:
                // Retry a dropped frame promptly, back off on repeated misses.
                gearDue = now + (value >= 0 || gearSeen ? 350 : 15000);
                gearSeen = value >= 0;
                break;
            case 0x0d: speedDue = now + 500; break;
            case 0x0c: rpmDue = now + 200; break;
            case 0x33:
                baroDue = now + 30000;
                // MAP is useful for boost only after a valid atmospheric reading.
                mapDue = value > 0 ? Math.min(mapDue, now) : Long.MAX_VALUE;
                break;
            case 0x0b: mapDue = now + (value > 0 ? 250 : 10000); break;
        }
    }
}
