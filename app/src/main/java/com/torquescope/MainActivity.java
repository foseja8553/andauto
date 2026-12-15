package com.torquescope;

import android.Manifest;
import android.app.Activity;
import android.app.AlertDialog;
import android.bluetooth.BluetoothAdapter;
import android.bluetooth.BluetoothDevice;
import android.bluetooth.BluetoothSocket;
import android.content.pm.PackageManager;
import android.os.Build;
import android.os.Bundle;
import android.os.Handler;
import android.os.Looper;
import android.os.SystemClock;
import android.view.View;
import android.view.WindowManager;
import android.webkit.JavascriptInterface;
import android.webkit.WebSettings;
import android.webkit.WebView;
import android.webkit.WebViewClient;

import org.json.JSONObject;

import java.io.IOException;
import java.util.Locale;
import java.util.UUID;
import java.util.concurrent.Executors;
import java.util.concurrent.ScheduledExecutorService;
import java.util.concurrent.ScheduledFuture;
import java.util.concurrent.TimeUnit;

public class MainActivity extends Activity {
    static { System.loadLibrary("pitwall_telemetry"); }
    private static native int decodeObd(String response, int pid);
    private static final UUID SPP = UUID.fromString("00001101-0000-1000-8000-00805F9B34FB");
    private final Handler ui = new Handler(Looper.getMainLooper());
    private final ScheduledExecutorService deadlines = Executors.newSingleThreadScheduledExecutor();
    private WebView display;
    private Session active;
    private boolean foreground;

    @Override public void onCreate(Bundle saved) {
        super.onCreate(saved);
        getWindow().addFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON);
        display = new WebView(this);
        display.setBackgroundColor(0xff0d1015);
        WebSettings settings = display.getSettings();
        settings.setBlockNetworkLoads(true);
        settings.setAllowContentAccess(false);
        settings.setAllowFileAccess(false); // Android assets remain available.
        settings.setJavaScriptEnabled(true);
        settings.setDomStorageEnabled(true);
        display.setWebViewClient(new WebViewClient() {
            @Override public boolean shouldOverrideUrlLoading(WebView view, String url) {
                return true;
            }
        });
        display.addJavascriptInterface(new Controls(), "Pitwall");
        setContentView(display);
        display.loadUrl("file:///android_asset/index.html");
    }

    @Override public void onWindowFocusChanged(boolean focused) {
        super.onWindowFocusChanged(focused);
        if (focused) {
            getWindow().getDecorView().setSystemUiVisibility(
                View.SYSTEM_UI_FLAG_IMMERSIVE_STICKY | View.SYSTEM_UI_FLAG_FULLSCREEN |
                View.SYSTEM_UI_FLAG_HIDE_NAVIGATION);
        }
    }

    private final class Controls {
        @JavascriptInterface public void choose() {
            ui.post(() -> { if (foreground && active == null) chooseDevice(); });
        }
        @JavascriptInterface public void disconnect() {
            ui.post(() -> { if (active != null) stop(""); });
        }
    }

    private void notice(String message) {
        display.evaluateJavascript("vehicle.notice(" + JSONObject.quote(message) + ")", null);
    }

    private void chooseDevice() {
        if (Build.VERSION.SDK_INT >= 31 &&
            checkSelfPermission(Manifest.permission.BLUETOOTH_CONNECT) != PackageManager.PERMISSION_GRANTED) {
            requestPermissions(new String[]{Manifest.permission.BLUETOOTH_CONNECT}, 10);
            return;
        }
        try {
            BluetoothAdapter adapter = BluetoothAdapter.getDefaultAdapter();
            if (adapter == null) { notice("블루투스를 지원하지 않는 기기입니다."); return; }
            if (!adapter.isEnabled()) { notice("블루투스를 켠 뒤 다시 연결하세요."); return; }
            BluetoothDevice[] list = adapter.getBondedDevices().toArray(new BluetoothDevice[0]);
            if (list.length == 0) { notice("휴대폰 설정에서 OBD 동글을 먼저 페어링하세요."); return; }
            String[] names = new String[list.length];
            for (int i=0; i<list.length; i++) {
                String name = list[i].getName();
                names[i] = (name == null ? "이름 없음" : name) + "  " + list[i].getAddress();
            }
            new AlertDialog.Builder(this).setTitle("페어링된 OBD 동글 선택")
                .setItems(names, (dialog, index) -> start(list[index]))
                .setNegativeButton("취소", null).show();
        } catch (SecurityException denied) {
            notice("주변 기기 권한을 확인하세요.");
        }
    }

    @Override public void onRequestPermissionsResult(int code, String[] permissions, int[] results) {
        super.onRequestPermissionsResult(code, permissions, results);
        if (code != 10) return;
        if (results.length > 0 && results[0] == PackageManager.PERMISSION_GRANTED) chooseDevice();
        else notice("OBD 연결에 주변 기기 권한이 필요합니다.");
    }

    private void start(BluetoothDevice device) {
        if (!foreground || active != null) return;
        try {
            Session session = new Session(device.createRfcommSocketToServiceRecord(SPP));
            active = session;
            display.evaluateJavascript("vehicle.state('connecting')", null);
            new Thread(session, "pitwall-obd").start();
        } catch (IOException | SecurityException error) {
            notice("동글의 페어링과 주변 기기 권한을 확인하세요.");
        }
    }

    private void stop(String reason) {
        Session old = active;
        active = null;
        if (old != null) old.close();
        display.evaluateJavascript("vehicle.state('waiting'," + JSONObject.quote(reason) + ")", null);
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
            int value = decodeObd(command(Pids.request(pid), 3000), pid);
            long now = SystemClock.elapsedRealtime();
            if (value >= 0) lastValid = now;
            if (Pids.isInput(pid) && value >= 0) validCount++;
            double hz = -1;
            if (now-windowStart >= 1000 && Pids.isInput(pid)) {
                hz = validCount*1000.0/(now-windowStart);
                windowStart = now;
                validCount = 0;
            }
            String js = "vehicle.sample(" + pid + "," + value + "," + hz + "," + (now-start) + ")";
            ui.post(() -> {
                if (active == this) display.evaluateJavascript(js, null);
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

    @Override protected void onStart() {
        super.onStart();
        foreground = true;
        display.onResume();
    }

    @Override protected void onStop() {
        foreground = false;
        if (active != null) stop("");
        display.onPause();
        super.onStop();
    }

    @Override protected void onDestroy() {
        ui.removeCallbacksAndMessages(null);
        deadlines.shutdownNow();
        display.removeJavascriptInterface("Pitwall");
        display.destroy();
        super.onDestroy();
    }
}
