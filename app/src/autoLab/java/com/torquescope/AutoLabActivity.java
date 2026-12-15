package com.torquescope;

import android.widget.Toast;
import androidx.car.app.connection.CarConnection;
import androidx.lifecycle.LiveData;
import androidx.lifecycle.Observer;

/** Projection is a phone-to-host connection, independent of the app's launcher eligibility. */
public final class AutoLabActivity extends MainActivity {
    private LiveData<Integer> connection;
    private Boolean projected;
    private final Observer<Integer> observer = type -> {
        boolean next = type != null && type == CarConnection.CONNECTION_TYPE_PROJECTION;
        if (next || Boolean.TRUE.equals(projected)) {
            Toast.makeText(this, next ? "Android Auto 연결 감지" : "Android Auto 연결 해제",
                    Toast.LENGTH_SHORT).show();
        }
        projected = next;
    };

    @Override protected void onStart() {
        super.onStart();
        projected = null;
        connection = new CarConnection(this).getType();
        connection.observeForever(observer);
    }

    @Override protected void onStop() {
        connection.removeObserver(observer);
        super.onStop();
    }

    @Override protected String deviceTitle() {
        return super.deviceTitle() + "\nAndroid Auto " +
                (projected == null ? "확인 중" : projected ? "연결 감지" : "연결 미감지");
    }
}
