package com.torquescope;

import android.Manifest;
import android.app.Activity;
import android.app.AlertDialog;
import android.bluetooth.BluetoothAdapter;
import android.bluetooth.BluetoothDevice;
import android.content.pm.PackageManager;
import android.os.Build;
import android.os.Bundle;
import android.os.Handler;
import android.os.Looper;
import android.view.View;
import android.view.WindowManager;
import android.webkit.JavascriptInterface;
import android.webkit.WebSettings;
import android.webkit.WebView;
import android.webkit.WebViewClient;

import org.json.JSONObject;

import java.io.IOException;

public class MainActivity extends Activity implements ObdLink.Listener {
    static { System.loadLibrary("pitwall_telemetry"); }
    static native int decodeObd(String response, int pid);
    private final Handler ui = new Handler(Looper.getMainLooper());
    private final ObdLink link = ObdLink.INSTANCE;
    private WebView display;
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
            @Override public void onPageFinished(WebView view, String url) {
                if (foreground && link.active()) onState(true, "");
            }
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
            ui.post(() -> { if (foreground && !link.active()) chooseDevice(); });
        }
        @JavascriptInterface public void disconnect() {
            ui.post(() -> { if (foreground) link.stop(""); });
        }
    }

    private void notice(String message) {
        display.evaluateJavascript("vehicle.notice(" + JSONObject.quote(message) + ")", null);
    }

    protected String deviceTitle() { return "페어링된 OBD 동글 선택"; }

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
            new AlertDialog.Builder(this).setTitle(deviceTitle())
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
        if (!foreground) return;
        try {
            link.start(device);
        } catch (IOException | SecurityException error) {
            notice("동글의 페어링과 주변 기기 권한을 확인하세요.");
        }
    }

    @Override public void onState(boolean active, String reason) {
        String state = active ? "connecting" : "waiting";
        display.evaluateJavascript("vehicle.state('" + state + "'," + JSONObject.quote(reason) + ")", null);
    }

    @Override public void onSample(int pid, int value, double hz, long ms) {
        display.evaluateJavascript("vehicle.sample(" + pid + "," + value + "," + hz + "," + ms + ")", null);
    }

    @Override protected void onStart() {
        super.onStart();
        foreground = true;
        display.onResume();
        link.attach(this);
    }

    @Override protected void onStop() {
        foreground = false;
        if (link.active()) onState(false, "");
        link.detach(this);
        display.onPause();
        super.onStop();
    }

    @Override protected void onDestroy() {
        ui.removeCallbacksAndMessages(null);
        display.removeJavascriptInterface("Pitwall");
        display.destroy();
        super.onDestroy();
    }
}
