package com.torquescope;

import java.util.Arrays;

/** Last actual ECU replies on the UI thread. Never populated by demo or replay. */
final class Readings {
    private final int[] values = new int[256];
    private final long[] received = new long[256];
    private int pedal;

    Readings() { clear(); }

    void clear() {
        Arrays.fill(values, -1);
        pedal = 0;
    }

    void record(int pid, int value, long now) {
        if (Pids.isInput(pid)) pedal = pid;
        if (pid == 0x33 && value <= 0) values[0x0b] = -1;
        values[pid] = value;
        received[pid] = now;
    }

    int get(int pid, long now) {
        long age = now - received[pid];
        return age < 0 || age > (pid == 0x33 ? 35000 : 2200) ? -1 : values[pid];
    }

    int pedalPid() { return pedal; }

    boolean receiving(long now) {
        return get(pedal, now) >= 0 || get(0x0c, now) >= 0 || get(0x0d, now) >= 0
                || get(0xa4, now) >= 0 || get(0x0b, now) > 0;
    }
}
