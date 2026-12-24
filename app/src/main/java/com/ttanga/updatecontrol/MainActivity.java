package com.ttanga.updatecontrol;

import android.app.Activity;
import android.content.ComponentName;
import android.content.ServiceConnection;
import android.content.pm.PackageManager;
import android.os.Bundle;
import android.os.IBinder;
import android.view.Gravity;
import android.widget.LinearLayout;
import android.widget.ScrollView;
import android.widget.Switch;
import android.widget.TextView;

import rikka.shizuku.Shizuku;

import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;

public final class MainActivity extends Activity {
    private static final int REQUEST_CODE = 1001;
    private static final String FOTA = "com.wssyncmldm";
    private static final String SOAGENT = "com.sec.android.soagent";

    private final ExecutorService executor = Executors.newSingleThreadExecutor();
    private ICommandService remote;
    private Shizuku.UserServiceArgs serviceArgs;
    private Switch fotaSwitch, soagentSwitch, otaSwitch;
    private TextView status;
    private boolean updatingUi;

    private final Shizuku.OnBinderReceivedListener binderReceived =
            () -> runOnUiThread(this::connectShizuku);
    private final Shizuku.OnBinderDeadListener binderDead =
            () -> runOnUiThread(() -> {
                remote = null;
                setControlsEnabled(false);
                status.setText("Shizuku отключён. Запусти службу Shizuku.");
            });
    private final Shizuku.OnRequestPermissionResultListener permissionResult =
            (requestCode, grantResult) -> {
                if (requestCode == REQUEST_CODE) {
                    if (grantResult == PackageManager.PERMISSION_GRANTED) connectShizuku();
                    else status.setText("Разрешение Shizuku не предоставлено.");
                }
            };

    private final ServiceConnection serviceConnection = new ServiceConnection() {
        @Override public void onServiceConnected(ComponentName name, IBinder service) {
            remote = ICommandService.Stub.asInterface(service);
            runOnUiThread(() -> {
                status.setText("Shizuku подключён. Читаю параметры…");
                refreshStates();
            });
        }
        @Override public void onServiceDisconnected(ComponentName name) {
            remote = null;
            runOnUiThread(() -> {
                setControlsEnabled(false);
                status.setText("Служба управления отключена.");
            });
        }
    };

    @Override protected void onCreate(Bundle savedInstanceState) {
        super.onCreate(savedInstanceState);
        buildUi();
        Shizuku.addBinderReceivedListenerSticky(binderReceived);
        Shizuku.addBinderDeadListener(binderDead);
        Shizuku.addRequestPermissionResultListener(permissionResult);
        connectShizuku();
    }

    private void buildUi() {
        int pad = dp(20);
        LinearLayout content = new LinearLayout(this);
        content.setOrientation(LinearLayout.VERTICAL);
        content.setPadding(pad, pad, pad, pad);

        TextView title = new TextView(this);
        title.setText("Android Update Control");
        title.setTextSize(24);
        content.addView(title);

        TextView description = new TextView(this);
        description.setText("Управление системными компонентами обновления. Изменения применяются к основному пользователю (user 0).");
        description.setTextSize(14);
        description.setPadding(0, dp(8), 0, dp(8));
        content.addView(description);

        status = new TextView(this);
        status.setText("Проверка Shizuku…");
        status.setTextSize(14);
        status.setPadding(0, dp(12), 0, dp(12));
        content.addView(status);

        fotaSwitch = addSwitch(content, "FOTA Agent", FOTA);
        soagentSwitch = addSwitch(content, "Software Update Agent", SOAGENT);
        otaSwitch = addSwitch(content, "Запрет автоматического планирования OTA", "ota_disable_automatic_update");

        TextView note = new TextView(this);
        note.setText("Переключатели независимы. Включённый переключатель означает, что соответствующий компонент отключён или автоматическое планирование запрещено.");
        note.setTextSize(12);
        note.setPadding(0, dp(16), 0, dp(12));
        content.addView(note);

        android.widget.Button connect = new android.widget.Button(this);
        connect.setText("Подключить / обновить состояние");
        connect.setOnClickListener(v -> connectShizuku());
        content.addView(connect);

        ScrollView scroll = new ScrollView(this);
        scroll.addView(content);
        setContentView(scroll);
        setControlsEnabled(false);
    }

    private Switch addSwitch(LinearLayout parent, String label, String key) {
        Switch control = new Switch(this);
        control.setText(label);
        control.setTextSize(16);
        control.setPadding(0, dp(16), 0, dp(16));
        control.setGravity(Gravity.CENTER_VERTICAL);
        control.setEnabled(false);
        control.setOnCheckedChangeListener((button, checked) -> {
            if (updatingUi || remote == null) return;
            setControlsEnabled(false);
            status.setText("Применяю изменение…");
            executor.execute(() -> {
                String result;
                try {
                    ICommandService service = remote;
                    if (service == null) throw new IllegalStateException("Shizuku недоступен");
                    result = "ota_disable_automatic_update".equals(key)
                            ? service.setOtaFlag(checked)
                            : service.setPackageDisabled(key, checked);
                } catch (Exception e) {
                    result = "error: " + e.getMessage();
                }
                final String message = result;
                runOnUiThread(() -> {
                    status.setText("Результат: " + message);
                    refreshStates();
                });
            });
        });
        parent.addView(control);
        return control;
    }

    private void connectShizuku() {
        if (!Shizuku.pingBinder()) {
            remote = null;
            setControlsEnabled(false);
            status.setText("Shizuku не запущен. Запусти его и нажми кнопку подключения.");
            return;
        }
        if (Shizuku.checkSelfPermission() != PackageManager.PERMISSION_GRANTED) {
            status.setText("Запрашиваю разрешение Shizuku…");
            Shizuku.requestPermission(REQUEST_CODE);
            return;
        }
        if (remote != null) {
            refreshStates();
            return;
        }
        status.setText("Подключаю привилегированную службу…");
        serviceArgs = new Shizuku.UserServiceArgs(
                new ComponentName(getPackageName(), CommandService.class.getName()))
                .daemon(false).tag("android-update-control").version(1)
                .processNameSuffix("updatecontrol");
        try {
            Shizuku.bindUserService(serviceArgs, serviceConnection);
        } catch (Exception e) {
            status.setText("Ошибка подключения: " + e.getMessage());
        }
    }

    private void refreshStates() {
        ICommandService service = remote;
        if (service == null) return;
        setControlsEnabled(false);
        executor.execute(() -> {
            String fota, soagent, ota;
            try {
                fota = service.getPackageState(FOTA);
                soagent = service.getPackageState(SOAGENT);
                ota = service.getOtaFlag();
            } catch (Exception e) {
                fota = soagent = ota = "error: " + e.getMessage();
            }
            final String a = fota, b = soagent, c = ota;
            runOnUiThread(() -> {
                updatingUi = true;
                fotaSwitch.setChecked("disabled".equals(a));
                soagentSwitch.setChecked("disabled".equals(b));
                otaSwitch.setChecked("1".equals(c));
                fotaSwitch.setText("FOTA Agent — " + stateLabel(a));
                soagentSwitch.setText("Software Update Agent — " + stateLabel(b));
                otaSwitch.setText("Запрет автоматического планирования OTA — " + stateLabel(c));
                updatingUi = false;
                setControlsEnabled(true);
                status.setText("Состояние считано.");
            });
        });
    }

    private String stateLabel(String state) {
        if ("disabled".equals(state)) return "отключён";
        if ("enabled".equals(state)) return "включён";
        if ("not-installed".equals(state)) return "не установлен";
        if ("1".equals(state)) return "запрещено";
        if ("0".equals(state)) return "разрешено";
        return state;
    }

    private void setControlsEnabled(boolean enabled) {
        if (fotaSwitch != null) fotaSwitch.setEnabled(enabled);
        if (soagentSwitch != null) soagentSwitch.setEnabled(enabled);
        if (otaSwitch != null) otaSwitch.setEnabled(enabled);
    }

    private int dp(int value) {
        return (int) (value * getResources().getDisplayMetrics().density + 0.5f);
    }

    @Override protected void onDestroy() {
        Shizuku.removeBinderReceivedListener(binderReceived);
        Shizuku.removeBinderDeadListener(binderDead);
        Shizuku.removeRequestPermissionResultListener(permissionResult);
        if (serviceArgs != null) {
            try { Shizuku.unbindUserService(serviceArgs, serviceConnection, true); }
            catch (Exception ignored) { }
        }
        executor.shutdownNow();
        super.onDestroy();
    }
}
