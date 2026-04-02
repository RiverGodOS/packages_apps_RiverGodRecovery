/*
 * RiverGod OS - RiverGod Recovery (полностью своё, не форк TWRP)
 */
package com.rivergod.recovery;

import android.app.Activity;
import android.app.AlertDialog;
import android.content.Intent;
import android.os.Bundle;
import android.os.PowerManager;
import android.os.RecoverySystem;
import android.view.KeyEvent;
import android.widget.ArrayAdapter;
import android.widget.AdapterView;
import android.widget.ListView;
import android.widget.TextView;
import android.widget.Toast;

import java.io.File;
import java.text.SimpleDateFormat;
import java.util.ArrayList;
import java.util.Date;
import java.util.List;
import java.util.Locale;

public class RiverGodRecoveryActivity extends Activity {

    private ListView mMenuList;
    private TextView mHeader;
    private TextView mLogView;

    private enum Screen { MAIN, WIPE, BACKUP, MOUNT, ADVANCED }
    private Screen mCurrentScreen = Screen.MAIN;
    private final List<String> mLog = new ArrayList<>();

    @Override
    protected void onCreate(Bundle savedInstanceState) {
        super.onCreate(savedInstanceState);
        setContentView(R.layout.activity_recovery);
        mMenuList = findViewById(R.id.menu_list);
        mHeader   = findViewById(R.id.recovery_header);
        mLogView  = findViewById(R.id.log_view);
        log("RiverGod Recovery v1.0");
        log("Устройство: " + android.os.Build.DEVICE);
        showMainMenu();
    }

    private void showMainMenu() {
        mCurrentScreen = Screen.MAIN;
        mHeader.setText("⚡ RiverGod Recovery v1.0");
        String[] items = {
            "📦  Прошить ZIP",
            "🗑  Wipe",
            "💾  Backup / Restore",
            "🔌  Монтирование",
            "📡  ADB Sideload",
            "🔧  Расширенные",
            "🔄  Перезагрузить",
            "🔒  В загрузчик",
            "⏻   Выключить"
        };
        setMenu(items, (p, v, pos, id) -> {
            switch (pos) {
                case 0: showFlashMenu(); break;
                case 1: showWipeMenu(); break;
                case 2: showBackupMenu(); break;
                case 3: showMountMenu(); break;
                case 4: startAdbSideload(); break;
                case 5: showAdvancedMenu(); break;
                case 6: doReboot(null); break;
                case 7: doReboot("bootloader"); break;
                case 8: doPowerOff(); break;
            }
        });
    }

    // ── Flash ─────────────────────────────────────────────────────────────────

    private void showFlashMenu() {
        mHeader.setText("📦 Прошить ZIP");
        final List<String> paths = findZipFiles();
        List<String> display = new ArrayList<>();
        display.add("← Назад");
        display.addAll(paths);
        setMenu(display.toArray(new String[0]), (p, v, pos, id) -> {
            if (pos == 0) { showMainMenu(); return; }
            confirmFlash(paths.get(pos - 1));
        });
    }

    private List<String> findZipFiles() {
        List<String> result = new ArrayList<>();
        for (String dir : new String[]{"/sdcard", "/data/media/0", "/external_sd"}) {
            File d = new File(dir);
            if (!d.exists()) continue;
            File[] files = d.listFiles(f -> f.getName().endsWith(".zip"));
            if (files != null) for (File f : files) result.add(f.getAbsolutePath());
        }
        if (result.isEmpty()) result.add("(ZIP не найдены)");
        return result;
    }

    private void confirmFlash(final String path) {
        new AlertDialog.Builder(this)
            .setTitle("Прошить?").setMessage(path)
            .setPositiveButton("ДА", (d, w) -> flashZip(path))
            .setNegativeButton("Отмена", null).show();
    }

    private void flashZip(final String path) {
        log("Прошивка: " + path);
        new Thread(() -> {
            try {
                File zip = new File(path);
                RecoverySystem.verifyPackage(zip, null, null);
                log("✓ Подпись верна");
                RecoverySystem.installPackage(this, zip);
            } catch (Exception e) {
                log("✗ " + e.getMessage());
                runOnUiThread(() -> Toast.makeText(this, "Ошибка: " + e.getMessage(), Toast.LENGTH_LONG).show());
            }
        }).start();
    }

    // ── Wipe ──────────────────────────────────────────────────────────────────

    private void showWipeMenu() {
        mCurrentScreen = Screen.WIPE;
        mHeader.setText("🗑 Wipe");
        setMenu(new String[]{
            "← Назад", "⚠ Wipe Data", "Wipe Cache",
            "Wipe Dalvik", "Wipe System", "Wipe Все"
        }, (p, v, pos, id) -> {
            switch (pos) {
                case 0: showMainMenu(); break;
                case 1: confirmWipe("data"); break;
                case 2: doWipe("cache"); break;
                case 3: wipeDalvik(); break;
                case 4: confirmWipe("system"); break;
                case 5: confirmWipe("all"); break;
            }
        });
    }

    private void confirmWipe(final String target) {
        new AlertDialog.Builder(this)
            .setTitle("⚠ Wipe " + target + "?")
            .setMessage("Это удалит данные на разделе: " + target)
            .setPositiveButton("СТЕРЕТЬ", (d, w) -> {
                if ("all".equals(target)) { doWipe("data"); doWipe("cache"); wipeDalvik(); }
                else doWipe(target);
            })
            .setNegativeButton("Отмена", null).show();
    }

    private void doWipe(final String partition) {
        log("Wipe: " + partition);
        new Thread(() -> {
            try {
                switch (partition) {
                    case "cache": RecoverySystem.rebootWipeCache(this); break;
                    case "data":  RecoverySystem.rebootWipeUserData(this); break;
                    default: runCommand("busybox mke2fs /dev/block/bootdevice/by-name/" + partition); break;
                }
                log("✓ " + partition + " очищен");
            } catch (Exception e) {
                log("✗ Wipe " + partition + ": " + e.getMessage());
            }
        }).start();
    }

    private void wipeDalvik() {
        new Thread(() -> {
            runCommand("rm -rf /data/dalvik-cache /cache/dalvik-cache");
            log("✓ Dalvik очищен");
        }).start();
    }

    // ── Backup ────────────────────────────────────────────────────────────────

    private void showBackupMenu() {
        mHeader.setText("💾 Backup / Restore");
        final String backupDir = "/sdcard/RiverGodBackup";
        new File(backupDir).mkdirs();
        setMenu(new String[]{"← Назад", "💾 Создать backup", "📂 Восстановить"},
            (p, v, pos, id) -> {
                switch (pos) {
                    case 0: showMainMenu(); break;
                    case 1: createBackup(backupDir); break;
                    case 2: showRestoreMenu(backupDir); break;
                }
            });
    }

    private void createBackup(final String backupDir) {
        String ts = new SimpleDateFormat("yyyyMMdd_HHmmss", Locale.getDefault()).format(new Date());
        final String dst = backupDir + "/" + ts;
        new File(dst).mkdirs();
        log("Backup → " + dst);
        new Thread(() -> {
            for (String part : new String[]{"system","data","boot","vendor"}) {
                log("Backup: " + part + "...");
                int ret = runCommand("dd if=/dev/block/bootdevice/by-name/" + part
                    + " of=" + dst + "/" + part + ".img bs=4096");
                log(ret == 0 ? "✓ " + part : "✗ " + part + " (err=" + ret + ")");
            }
            runOnUiThread(() -> Toast.makeText(this, "✓ Backup: " + dst, Toast.LENGTH_LONG).show());
        }).start();
    }

    private void showRestoreMenu(final String backupDir) {
        File[] backups = new File(backupDir).listFiles(File::isDirectory);
        if (backups == null || backups.length == 0) {
            Toast.makeText(this, "Бэкапы не найдены", Toast.LENGTH_SHORT).show();
            return;
        }
        final File[] dirs = backups;
        List<String> items = new ArrayList<>();
        items.add("← Назад");
        for (File b : dirs) items.add(b.getName());
        setMenu(items.toArray(new String[0]), (p, v, pos, id) -> {
            if (pos == 0) { showBackupMenu(); return; }
            restoreBackup(dirs[pos - 1].getAbsolutePath());
        });
    }

    private void restoreBackup(final String dir) {
        new AlertDialog.Builder(this)
            .setTitle("Восстановить?").setMessage(dir)
            .setPositiveButton("ДА", (d, w) -> new Thread(() -> {
                for (String part : new String[]{"system","data","boot","vendor"}) {
                    File img = new File(dir + "/" + part + ".img");
                    if (img.exists()) {
                        runCommand("dd if=" + img.getAbsolutePath()
                            + " of=/dev/block/bootdevice/by-name/" + part + " bs=4096");
                        log("✓ " + part + " восстановлен");
                    }
                }
                log("✓ Готово. Перезагрузка...");
                doReboot(null);
            }).start())
            .setNegativeButton("Отмена", null).show();
    }

    // ── Mount ─────────────────────────────────────────────────────────────────

    private void showMountMenu() {
        mCurrentScreen = Screen.MOUNT;
        mHeader.setText("🔌 Монтирование");
        setMenu(new String[]{
            "← Назад", "Монтировать /system", "Монтировать /vendor",
            "Монтировать /data", "Монтировать /cache", "Размонтировать всё"
        }, (p, v, pos, id) -> {
            switch (pos) {
                case 0: showMainMenu(); break;
                case 1: runCommand("mount /system"); log("✓ /system"); break;
                case 2: runCommand("mount /vendor"); log("✓ /vendor"); break;
                case 3: runCommand("mount /data");  log("✓ /data");   break;
                case 4: runCommand("mount /cache"); log("✓ /cache");  break;
                case 5: runCommand("umount /system /vendor /data /cache"); log("✓ Всё размонтировано"); break;
            }
        });
    }

    // ── Advanced ──────────────────────────────────────────────────────────────

    private void showAdvancedMenu() {
        mCurrentScreen = Screen.ADVANCED;
        mHeader.setText("🔧 Расширенные");
        setMenu(new String[]{
            "← Назад", "Просмотр логов", "Исправить разрешения",
            "Инфо об устройстве", "Проверить разделы"
        }, (p, v, pos, id) -> {
            switch (pos) {
                case 0: showMainMenu(); break;
                case 1: showLogs(); break;
                case 2: fixPermissions(); break;
                case 3: showDeviceInfo(); break;
                case 4: checkPartitions(); break;
            }
        });
    }

    private void showLogs() {
        StringBuilder sb = new StringBuilder();
        for (String l : mLog) sb.append(l).append("\n");
        new AlertDialog.Builder(this).setTitle("Логи")
            .setMessage(sb.toString()).setPositiveButton("OK", null).show();
    }

    private void fixPermissions() {
        new Thread(() -> {
            runCommand("chmod -R 755 /system/bin");
            runCommand("chmod -R 644 /system/etc");
            log("✓ Разрешения исправлены");
        }).start();
    }

    private void showDeviceInfo() {
        new AlertDialog.Builder(this).setTitle("Об устройстве")
            .setMessage("Устройство: " + android.os.Build.DEVICE
                + "\nAndroid: " + android.os.Build.VERSION.RELEASE
                + "\nЯдро: " + System.getProperty("os.version")
                + "\nABI: " + android.os.Build.SUPPORTED_ABIS[0])
            .setPositiveButton("OK", null).show();
    }

    private void checkPartitions() {
        new Thread(() -> {
            runCommand("e2fsck -n /dev/block/bootdevice/by-name/system");
            runCommand("e2fsck -n /dev/block/bootdevice/by-name/data");
            log("✓ Проверка завершена");
        }).start();
    }

    private void startAdbSideload() {
        runCommand("adb sideload");
        Toast.makeText(this, "ADB sideload запущен", Toast.LENGTH_LONG).show();
    }

    private void openTerminal() {
        startActivity(new Intent(this, RecoveryTerminalActivity.class));
    }

    // ── Питание ──────────────────────────────────────────────────────────────

    private void doReboot(String reason) {
        log("Перезагрузка: " + (reason != null ? reason : "system"));
        PowerManager pm = (PowerManager) getSystemService(POWER_SERVICE);
        if (pm != null) pm.reboot(reason);
    }

    private void doPowerOff() {
        PowerManager pm = (PowerManager) getSystemService(POWER_SERVICE);
        if (pm != null) pm.shutdown(false, "User requested", true);
    }

    // ── Утилиты ──────────────────────────────────────────────────────────────

    private int runCommand(String cmd) {
        try {
            Process p = Runtime.getRuntime().exec(new String[]{"sh", "-c", cmd});
            return p.waitFor();
        } catch (Exception e) {
            log("✗ cmd '" + cmd + "': " + e.getMessage());
            return -1;
        }
    }

    private void log(final String msg) {
        mLog.add(msg);
        android.util.Log.i("RGRecovery", msg);
        runOnUiThread(() -> {
            if (mLogView == null) return;
            int start = Math.max(0, mLog.size() - 8);
            StringBuilder sb = new StringBuilder();
            for (int i = start; i < mLog.size(); i++) sb.append(mLog.get(i)).append("\n");
            mLogView.setText(sb.toString());
        });
    }

    private void setMenu(String[] items, AdapterView.OnItemClickListener listener) {
        mMenuList.setAdapter(new ArrayAdapter<>(this, android.R.layout.simple_list_item_1, items));
        mMenuList.setOnItemClickListener(listener);
    }

    @Override
    public boolean onKeyDown(int keyCode, KeyEvent event) {
        if (keyCode == KeyEvent.KEYCODE_BACK && mCurrentScreen != Screen.MAIN) {
            showMainMenu();
            return true;
        }
        return super.onKeyDown(keyCode, event);
    }
}
