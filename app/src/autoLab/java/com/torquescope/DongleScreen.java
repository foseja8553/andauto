package com.torquescope;

import android.os.Handler;
import android.os.Looper;
import android.os.SystemClock;

import androidx.car.app.CarContext;
import androidx.car.app.Screen;
import androidx.car.app.model.Action;
import androidx.car.app.model.Pane;
import androidx.car.app.model.PaneTemplate;
import androidx.car.app.model.ParkedOnlyOnClickListener;
import androidx.car.app.model.Row;
import androidx.lifecycle.DefaultLifecycleObserver;
import androidx.lifecycle.LifecycleOwner;

import java.text.SimpleDateFormat;
import java.util.Date;
import java.util.Locale;

/** The host renders a static device status. Only a parked action can take a snapshot. */
final class DongleScreen extends Screen implements ObdLink.Listener, DefaultLifecycleObserver {
    private final ObdLink link = ObdLink.INSTANCE;
    private final Handler ui = new Handler(Looper.getMainLooper());
    private boolean visible, connected, receiving;
    private String captured, drivetrain, inputs;

    DongleScreen(CarContext context) {
        super(context);
        getLifecycle().addObserver(this);
    }

    @Override public void onStart(LifecycleOwner owner) {
        visible = true;
        link.attach(this);
        if (!connected) invalidate();
    }

    @Override public void onStop(LifecycleOwner owner) {
        visible = false;
        link.detach(this);
        ui.removeCallbacksAndMessages(null);
        connected = receiving = false;
        clearSnapshot();
    }

    @Override public void onState(boolean active, String reason) {
        boolean wasReceiving = receiving;
        connected = active;
        updateStatus();
        if (visible && wasReceiving == receiving) invalidate();
    }

    @Override public void onSample(int pid, int value, double hz, long ms) {
        if (!receiving) updateStatus();
    }

    private final Runnable check = this::updateStatus;
    private final Runnable expire = this::clearSnapshot;

    private void updateStatus() {
        ui.removeCallbacks(check);
        boolean fresh = connected && link.readings.receiving(SystemClock.elapsedRealtime());
        if (fresh != receiving) {
            receiving = fresh;
            if (!fresh) clearSnapshot();
            else if (visible) invalidate();
        }
        if (visible && connected) ui.postDelayed(check, 1000);
    }

    private void clearSnapshot() {
        ui.removeCallbacks(expire);
        captured = drivetrain = inputs = null;
        if (visible) invalidate();
    }

    private static String show(int n, String unit) {
        return n < 0 ? "—" : n + unit;
    }

    private void capture() {
        if (!visible || !connected) return;
        updateStatus();
        if (!receiving) return;
        Readings r = link.readings;
        long now = SystemClock.elapsedRealtime();
        int a4 = r.get(0xa4, now);
        int gear = a4 >> 16;
        String transmission = "단수 —";
        if (gear >= 1 && gear <= 6) transmission = gear + "단";
        else if (a4 > 0) transmission = String.format(Locale.US, "기어비 %.3f", a4 / 1000.0);
        drivetrain = show(r.get(0x0d, now), " km/h") + " · "
                + show(r.get(0x0c, now), " rpm") + " · " + transmission;
        int map = r.get(0x0b, now), baro = r.get(0x33, now);
        String boost = map > 0 && baro > 0
                ? String.format(Locale.US, "%+.2f bar", (map - baro) / 100.0) : "—";
        int pid = r.pedalPid();
        String name = pid == 0x11 ? "스로틀" : pid == 0x5a ? "상대 페달" : "페달";
        inputs = "터보압 " + boost + " · " + name + " " + show(r.get(pid, now), "%");
        captured = new SimpleDateFormat("HH:mm:ss", Locale.US).format(new Date());
        ui.removeCallbacks(expire);
        ui.postDelayed(expire, 15000);
        invalidate();
    }

    private static Row row(String title, String text) {
        return new Row.Builder().setTitle(title).addText(text).build();
    }

    @Override public PaneTemplate onGetTemplate() {
        String status = !connected ? "안전하게 주차한 뒤 휴대폰에서 OBD를 연결하세요"
                : receiving ? "차량 응답 수신 중" : "차량 응답 대기 중";
        if (captured != null) status += " · " + captured + " 기록";
        Pane.Builder pane = new Pane.Builder()
                .addRow(row("ELM327 동글", status))
                .addRow(row("속도 · 회전수 · 기어", captured == null ? "주차 중 조회 가능" : drivetrain))
                .addRow(row("터보압 · 가속 입력", captured == null ? "주차 중 조회 가능" : inputs));
        if (receiving) {
            pane.addAction(new Action.Builder().setTitle("주차 중 조회")
                    .setOnClickListener(ParkedOnlyOnClickListener.create(this::capture)).build());
        }
        return new PaneTemplate.Builder(pane.build()).setHeaderAction(Action.APP_ICON)
                .setTitle("PITWALL  ·  TORRES J116").build();
    }
}
