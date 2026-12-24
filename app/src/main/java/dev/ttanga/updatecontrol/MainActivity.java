package dev.ttanga.updatecontrol;

import android.app.Activity;
import android.os.Bundle;
import android.os.Handler;
import android.os.Looper;
import android.view.Gravity;
import android.widget.LinearLayout;
import android.widget.ScrollView;
import android.widget.Switch;
import android.widget.TextView;
import android.widget.Toast;

import rikka.shizuku.Shizuku;

import java.io.BufferedReader;
import java.io.InputStreamReader;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;

public class MainActivity extends Activity {
    private static final int REQUEST_CODE = 1001;
    private static final String FOTA = "com.wssyncmldm";
    private static final String SOAGENT = "com.sec.android.soagent";

    private final ExecutorService executor = Executors.newSingleThreadExecutor();
    private final Handler main = new Handler(Looper.getMainLooper());
    private Switch fotaSwitch, soagentSwitch, autoSwitch;
    private TextView status;
    private boolean updating;

    private final Shizuku.OnRequestPermissionResultListener permissionListener = (requestCode, grantResult) -> {
        if (requestCode == REQUEST_CODE) {
            if (grantResult == android.content.pm.PackageManager.PERMISSION_GRANTED) refreshState();
            else setControlsEnabled(false, "Разрешение Shizuku не выдано. Выдайте его в Shizuku и нажмите «Обновить состояние».");
        }
    };
    private final Shizuku.OnBinderReceivedListener binderReceivedListener = this::refreshState;
    private final Shizuku.OnBinderDeadListener binderDeadListener = () ->
            main.post(() -> setControlsEnabled(false, "Shizuku не запущен. Запустите Shizuku и обновите состояние."));

    @Override public void onCreate(Bundle savedInstanceState) {
        super.onCreate(savedInstanceState);
        buildUi();
        Shizuku.addRequestPermissionResultListener(permissionListener);
        Shizuku.addBinderReceivedListenerSticky(binderReceivedListener);
        Shizuku.addBinderDeadListener(binderDeadListener);
        refreshState();
    }

    private void buildUi() {
        int pad = dp(20);
        LinearLayout content = new LinearLayout(this);
        content.setOrientation(LinearLayout.VERTICAL);
        content.setPadding(pad, dp(28), pad, pad);

        TextView title = new TextView(this);
        title.setText("Управление OTA-обновлениями");
        title.setTextSize(22);
        title.setGravity(Gravity.CENTER_VERTICAL);
        content.addView(title, matchWrap());

        TextView subtitle = new TextView(this);
        subtitle.setText("Три независимых системных параметра. Управление выполняется через Shizuku.");
        subtitle.setTextSize(14);
        subtitle.setPadding(0, dp(8), 0, dp(18));
        content.addView(subtitle, matchWrap());

        status = new TextView(this);
        status.setText("Проверка Shizuku…");
        status.setTextSize(14);
        status.setPadding(0, 0, 0, dp(16));
        content.addView(status, matchWrap());

        fotaSwitch = addSwitch(content, "Отключить FOTA Agent", "com.wssyncmldm — компонент Samsung FOTA");
        soagentSwitch = addSwitch(content, "Отключить Software Update Agent", "com.sec.android.soagent — агент обновлений");
        autoSwitch = addSwitch(content, "Запретить автоматическое планирование OTA", "ota_disable_automatic_update (1 = запрещено, 0 = разрешено)");

        TextView note = new TextView(this);
        note.setText("Переключатели независимы. Изменения сохраняются в Android после перезагрузки; Shizuku нужен только для выполнения команд. Отключение компонентов может блокировать штатные обновления безопасности.");
        note.setTextSize(12);
        note.setPadding(0, dp(18), 0, dp(18));
        content.addView(note, matchWrap());

        android.widget.Button refresh = new android.widget.Button(this);
        refresh.setText("Обновить состояние");
        refresh.setOnClickListener(v -> refreshState());
        content.addView(refresh, matchWrap());

        ScrollView scroll = new ScrollView(this);
        scroll.addView(content);
        setContentView(scroll);
    }

    private Switch addSwitch(LinearLayout parent, String label, String description) {
        TextView desc = new TextView(this);
        desc.setText(description);
        desc.setTextSize(12);
        desc.setPadding(0, dp(10), 0, 0);
        parent.addView(desc, matchWrap());

        Switch toggle = new Switch(this);
        toggle.setText(label);
        toggle.setTextSize(16);
        toggle.setPadding(0, dp(8), 0, dp(8));
        parent.addView(toggle, matchWrap());
        toggle.setEnabled(false);
        return toggle;
    }

    private void refreshState() {
        if (!Shizuku.pingBinder()) {
            setControlsEnabled(false, "Shizuku не запущен. Запустите его и нажмите «Обновить состояние».");
            return;
        }
        if (Shizuku.checkSelfPermission() != android.content.pm.PackageManager.PERMISSION_GRANTED) {
            setControlsEnabled(false, "Требуется разрешение Shizuku.");
            Shizuku.requestPermission(REQUEST_CODE);
            return;
        }
        setControlsEnabled(false, "Чтение параметров…");
        executor.execute(() -> {
            try {
                boolean fotaDisabled = packageDisabled(FOTA);
                boolean soagentDisabled = packageDisabled(SOAGENT);
                String value = run("settings get global ota_disable_automatic_update").trim();
                boolean autoDisabled = "1".equals(value);
                main.post(() -> {
                    updating = true;
                    fotaSwitch.setChecked(fotaDisabled);
                    soagentSwitch.setChecked(soagentDisabled);
                    autoSwitch.setChecked(autoDisabled);
                    updating = false;
                    setControlsEnabled(true, "Состояние прочитано. Shizuku подключён и авторизован.");
                    attachListeners();
                });
            } catch (Exception e) {
                main.post(() -> setControlsEnabled(false, "Ошибка чтения: " + e.getMessage()));
            }
        });
    }

    private boolean packageDisabled(String packageName) throws Exception {
        String output = run("pm list packages -d --user 0 " + packageName);
        return output.contains("package:" + packageName);
    }

    private void attachListeners() {
        fotaSwitch.setOnCheckedChangeListener((button, checked) -> {
            if (!updating) apply("FOTA Agent", "pm " + (checked ? "disable-user" : "enable") + " --user 0 " + FOTA);
        });
        soagentSwitch.setOnCheckedChangeListener((button, checked) -> {
            if (!updating) apply("Software Update Agent", "pm " + (checked ? "disable-user" : "enable") + " --user 0 " + SOAGENT);
        });
        autoSwitch.setOnCheckedChangeListener((button, checked) -> {
            if (!updating) apply("Автопланирование OTA", "settings put global ota_disable_automatic_update " + (checked ? "1" : "0"));
        });
    }

    private void apply(String label, String command) {
        setControlsEnabled(false, "Применение: " + label + "…");
        executor.execute(() -> {
            try {
                run(command);
                main.post(() -> {
                    Toast.makeText(this, label + ": команда выполнена", Toast.LENGTH_SHORT).show();
                    refreshState();
                });
            } catch (Exception e) {
                main.post(() -> {
                    Toast.makeText(this, "Ошибка: " + e.getMessage(), Toast.LENGTH_LONG).show();
                    refreshState();
                });
            }
        });
    }

    private String run(String command) throws Exception {
        Process process = Shizuku.newProcess(new String[]{"sh", "-c", command}, null, null);
        StringBuilder output = new StringBuilder();
        try (BufferedReader reader = new BufferedReader(new InputStreamReader(process.getInputStream()));
             BufferedReader errors = new BufferedReader(new InputStreamReader(process.getErrorStream()))) {
            String line;
            while ((line = reader.readLine()) != null) output.append(line).append('\n');
            StringBuilder errorText = new StringBuilder();
            while ((line = errors.readLine()) != null) errorText.append(line).append('\n');
            int code = process.waitFor();
            if (code != 0) throw new IllegalStateException(errorText.length() == 0 ? "exit code " + code : errorText.toString().trim());
        } finally {
            process.destroy();
        }
        return output.toString();
    }

    private void setControlsEnabled(boolean enabled, String message) {
        main.post(() -> {
            status.setText(message);
            fotaSwitch.setEnabled(enabled);
            soagentSwitch.setEnabled(enabled);
            autoSwitch.setEnabled(enabled);
        });
    }

    private LinearLayout.LayoutParams matchWrap() {
        return new LinearLayout.LayoutParams(LinearLayout.LayoutParams.MATCH_PARENT, LinearLayout.LayoutParams.WRAP_CONTENT);
    }
    private int dp(int value) { return (int) (value * getResources().getDisplayMetrics().density + 0.5f); }

    @Override protected void onDestroy() {
        Shizuku.removeRequestPermissionResultListener(permissionListener);
        Shizuku.removeBinderReceivedListener(binderReceivedListener);
        Shizuku.removeBinderDeadListener(binderDeadListener);
        executor.shutdownNow();
        super.onDestroy();
    }
}
