package com.torquescope;

public class PollScheduleTest {
    private static void check(boolean ok) { if (!ok) throw new AssertionError(); }
    public static void main(String[] args) {
        check(!Pids.isInput(0x0b) && !Pids.isInput(0x33) && Pids.isInput(0x49));
        check(!Pids.isInput(0xa4) && "01A4".equals(Pids.request(0xa4)));
        for (int millis : new int[]{5, 100, 600}) {
            PollSchedule schedule = new PollSchedule();
            int speed = 0, rpm = 0, map = 0, baro = 0, gear = 0;
            long now = 0, speedReady = 0, rpmReady = 0, mapReady = 0, baroReady = 0, gearReady = 0;
            for (int i = 0; i < 40; i++) {
                now += millis;
                int pid = schedule.next(now);
                if (pid == 0) continue;
                switch (pid) {
                    case 0xa4: check(now >= gearReady); gearReady = now + millis + 350; gear++; break;
                    case 0x0d: check(now >= speedReady); speedReady = now + millis + 500; speed++; break;
                    case 0x0c: check(now >= rpmReady); rpmReady = now + millis + 200; rpm++; break;
                    case 0x33: check(now >= baroReady); baroReady = now + millis + 30000; baro++; break;
                    case 0x0b: check(baro > 0 && now >= mapReady); mapReady = now + millis + 250; map++; break;
                    default: throw new AssertionError();
                }
                now += millis;
                schedule.completed(pid, now, 101);
            }
            check(speed > 0 && rpm > 0 && baro > 0 && map > 0 && gear > 0);
            if (millis == 600) check(speed >= 9 && rpm >= 9 && map >= 9 && gear >= 9);
            System.out.printf("%d ms: speed=%d rpm=%d MAP=%d BARO=%d gear=%d%n", millis, speed, rpm, map, baro, gear);
        }
        PollSchedule transientMiss = new PollSchedule();
        transientMiss.completed(0x0d, 300, 100);
        transientMiss.completed(0x0c, 600, 3000);
        transientMiss.completed(0x33, 0, -1);
        transientMiss.completed(0xa4, 0, 4 << 16);
        transientMiss.completed(0xa4, 350, -1);
        check(transientMiss.next(699) == 0 && transientMiss.next(700) == 0xa4);
        PollSchedule missing = new PollSchedule();
        int attempts = 0, retry = 0;
        for (int now = 0; now < 30000; now += 100) {
            int pid = missing.next(now);
            check(pid != 0x0b);
            if (pid == 0xa4) {
                check(now >= retry);
                retry = now + 15000;
                attempts++;
            }
            if (pid != 0) missing.completed(pid, now, -1);
        }
        check(attempts == 2);
    }
}
