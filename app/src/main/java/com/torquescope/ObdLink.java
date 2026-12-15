package com.torquescope;

import android.bluetooth.BluetoothDevice;
import android.bluetooth.BluetoothSocket;
import android.os.Handler;
import android.os.Looper;
import android.os.SystemClock;

import java.io.IOException;
import java.util.HashSet;
import java.util.Locale;
import java.util.Set;
import java.util.UUID;
import java.util.concurrent.Executors;
import java.util.concurrent.ScheduledExecutorService;
import java.util.concurrent.ScheduledFuture;
import java.util.concurrent.TimeUnit;

/** Main-thread owner of the single ELM socket. No connection without a visible client. */
final class ObdLink {
    interface Listener {
        void onState(boolean active, String reason);
        void onSample(int pid, int value, double hz, long ms);
    }

    static final ObdLink INSTANCE = new ObdLink();
    private static final UUID SPP = UUID.fromString("00001101-0000-1000-8000-00805F9B34FB");
    private final Handler ui = new Handler(Looper.getMainLooper());
    private final ScheduledExecutorService deadlines = Executors.newSingleThreadScheduledExecutor();
    private final Set<Listener> views = new HashSet<>();
    private Session active;
    final Readings readings = new Readings();

    private ObdLink() {}

    void attach(Listener view) {
        views.add(view);
        if (active != null) view.onState(true, "");
    }

    void detach(Listener view) {
        views.remove(view);
        if (views.isEmpty()) stop("");
    }

    boolean active() { return active != null; }

    void start(BluetoothDevice device) throws IOException {
        if (views.isEmpty() || active != null) return;
        active = new Session(device.createRfcommSocketToServiceRecord(SPP));
        for (Listener view : views) view.onState(true, "");
        new Thread(active, "pitwall-obd").start();
    }

    void stop(String reason) {
        if (active == null) return;
        Session old = active;
        active = null;
        old.close();
        readings.clear();
        for (Listener view : views) view.onState(false, reason);
    }

    private final class Session implements Runnable {
        private final BluetoothSocket socket;
        private volatile boolean closed;
        private ElmTransport link;
        private int validCount;
        private long windowStart;
        private long lastValid;
        private int gasPid;
        private int misses;
        private long retryAt;

        Session(BluetoothSocket socket) { this.socket = socket; }

        void close() {
            closed = true;
            try { socket.close(); } catch (IOException ignored) {}
        }

        private String command(String request, int timeout) throws IOException {
            if (closed) throw new IOException("Closed");
            return link.command(request, timeout);
        }

        private int sample(int pid) throws IOException {
            long start = SystemClock.elapsedRealtime();
            int value = MainActivity.decodeObd(command(Pids.request(pid), 3000), pid);
            long now = SystemClock.elapsedRealtime();
            if (value >= 0) lastValid = now;
            if (Pids.isInput(pid) && value >= 0) validCount++;
            double hz = -1;
            if (now-windowStart >= 1000 && Pids.isInput(pid)) {
                hz = validCount*1000.0/(now-windowStart);
                windowStart = now;
                validCount = 0;
            }
            double rate = hz;
            ui.post(() -> {
                if (active != this) return;
                readings.record(pid, value, now);
                for (Listener view : views) view.onSample(pid, value, rate, now-start);
            });
            return value;
        }

        private void poll() throws IOException {
            PollSchedule schedule = new PollSchedule();
            windowStart = lastValid = SystemClock.elapsedRealtime();
            while (!closed) {
                long now = SystemClock.elapsedRealtime();
                if (gasPid == 0 && now >= retryAt) {
                    for (int pid : Pids.INPUTS) {
                        if (sample(pid) >= 0) {
                            gasPid = pid;
                            break;
                        }
                    }
                    retryAt = SystemClock.elapsedRealtime()+10000;
                } else if (gasPid != 0) {
                    if (sample(gasPid) >= 0) misses = 0;
                    else if (++misses >= 3) {
                        gasPid = 0;
                        misses = 0;
                        retryAt = 0;
                    }
                }
                now = SystemClock.elapsedRealtime();
                if (now-lastValid > 12000) throw new IOException("No readings");
                int secondary = schedule.next(now);
                if (secondary != 0) {
                    int value = sample(secondary);
                    schedule.completed(secondary, SystemClock.elapsedRealtime(), value);
                } else if (gasPid == 0) {
                    // Unsupported inputs must not cause an unbounded request loop.
                    SystemClock.sleep(40);
                }
            }
        }

        @Override public void run() {
            String error = "동글 연결 실패 · 페어링과 SPP 지원 여부를 확인하세요.";
            try {
                ScheduledFuture<?> timeout = deadlines.schedule(this::close, 12, TimeUnit.SECONDS);
                try {
                    socket.connect();
                    link = new ElmTransport(socket.getInputStream(),socket.getOutputStream(),deadlines,this::close);
                } finally { timeout.cancel(false); }
                error = "차량 응답 없음 · 시동과 동글 상태를 확인하세요.";
                command("ATZ",5000);
                for (String cmd : new String[]{"ATE0","ATL0","ATS0","ATH0","ATSP0","ATAT1"}) command(cmd,2000);
                String hello = command("0100",12000).toUpperCase(Locale.US);
                if (hello.contains("UNABLE TO CONNECT") || hello.contains("CAN ERROR")) {
                    throw new IOException("No ECU");
                }
                error = "차량 데이터 수신이 중단됐습니다. 동글을 다시 연결하세요.";
                poll();
            } catch (IOException | SecurityException failure) {
                // Report only to the session that owns the screen.
            } finally {
                close();
                String message = error;
                ui.post(() -> { if (active == this) stop(message); });
            }
        }
    }

}
