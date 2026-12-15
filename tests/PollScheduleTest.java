package com.torquescope;

public class PollScheduleTest {
    private static void check(boolean ok) { if (!ok) throw new AssertionError(); }
    public static void main(String[] args) {
        check(!Pids.isInput(0x0b) && !Pids.isInput(0x33) && Pids.isInput(0x49));
        for (int millis : new int[]{5, 100, 600}) {
            PollSchedule schedule = new PollSchedule();
            int speed = 0, rpm = 0, map = 0, baro = 0;
            long now = 0, speedReady = 0, rpmReady = 0, mapReady = 0, baroReady = 0;
            for (int i = 0; i < 40; i++) {
                now += millis;
                int pid = schedule.next(now);
                if (pid == 0) continue;
                switch (pid) {
                    case 0x0d: check(now >= speedReady); speedReady = now + millis + 500; speed++; break;
                    case 0x0c: check(now >= rpmReady); rpmReady = now + millis + 200; rpm++; break;
                    case 0x33: check(now >= baroReady); baroReady = now + millis + 30000; baro++; break;
                    case 0x0b: check(baro > 0 && now >= mapReady); mapReady = now + millis + 250; map++; break;
                    default: throw new AssertionError();
                }
                now += millis;
                schedule.completed(pid, now, 101);
            }
            check(speed > 0 && rpm > 0 && baro > 0 && map > 0);
            if (millis == 600) check(speed >= 10 && rpm >= 10 && map >= 10);
            System.out.printf("%d ms: speed=%d rpm=%d MAP=%d BARO=%d%n", millis, speed, rpm, map, baro);
        }
        PollSchedule missing = new PollSchedule();
        for (int now = 0; now < 30000; now += 100) {
            int pid = missing.next(now);
            check(pid != 0x0b);
            if (pid != 0) missing.completed(pid, now, -1);
        }
    }
}
