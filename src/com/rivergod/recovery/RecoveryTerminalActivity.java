/*
 * RiverGod Recovery - Встроенный терминал
 * Позволяет выполнять shell команды прямо из Recovery
 */
package com.rivergod.recovery;

import android.app.Activity;
import android.os.Bundle;
import android.os.Handler;
import android.os.Looper;
import android.view.KeyEvent;
import android.view.View;
import android.view.inputmethod.EditorInfo;
import android.widget.EditText;
import android.widget.ScrollView;
import android.widget.TextView;

import java.io.BufferedReader;
import java.io.IOException;
import java.io.InputStreamReader;
import java.io.OutputStream;
import java.util.ArrayList;
import java.util.List;

public class RecoveryTerminalActivity extends Activity {

    private TextView mOutput;
    private EditText mInput;
    private ScrollView mScroll;
    private Handler mHandler = new Handler(Looper.getMainLooper());

    private Process mShell;
    private OutputStream mShellIn;
    private BufferedReader mShellOut;
    private BufferedReader mShellErr;

    // История команд
    private final List<String> mHistory = new ArrayList<>();
    private int mHistoryIndex = -1;

    @Override
    protected void onCreate(Bundle savedInstanceState) {
        super.onCreate(savedInstanceState);
        setContentView(R.layout.activity_terminal);

        mOutput = findViewById(R.id.terminal_output);
        mInput  = findViewById(R.id.terminal_input);
        mScroll = findViewById(R.id.terminal_scroll);

        startShell();
        setupInput();

        print("RiverGod Recovery Terminal v1.0");
        print("Устройство: " + android.os.Build.DEVICE);
        print("Ядро: " + System.getProperty("os.version"));
        print("Введи команду и нажми Enter. 'exit' — закрыть.\n");
        print("$ ");
    }

    // ── Shell ─────────────────────────────────────────────────────────────────

    private void startShell() {
        try {
            ProcessBuilder pb = new ProcessBuilder("sh");
            pb.redirectErrorStream(false);
            pb.environment().put("TERM", "xterm");
            pb.environment().put("HOME", "/");
            pb.environment().put("PATH", "/sbin:/system/bin:/system/xbin:/vendor/bin");
            mShell = pb.start();
            mShellIn  = mShell.getOutputStream();
            mShellOut = new BufferedReader(new InputStreamReader(mShell.getInputStream()));
            mShellErr = new BufferedReader(new InputStreamReader(mShell.getErrorStream()));

            // Читаем stdout в фоне
            new Thread(this::readOutput).start();
            // Читаем stderr в фоне
            new Thread(this::readError).start();
        } catch (IOException e) {
            print("✗ Ошибка запуска shell: " + e.getMessage());
        }
    }

    private void readOutput() {
        try {
            char[] buf = new char[1024];
            int read;
            while ((read = mShellOut.read(buf, 0, buf.length)) != -1) {
                final String text = new String(buf, 0, read);
                mHandler.post(() -> { mOutput.append(text); scrollToBottom(); });
            }
        } catch (IOException e) {
            mHandler.post(() -> print("\n[stdout closed]"));
        }
    }

    private void readError() {
        try {
            char[] buf = new char[1024];
            int read;
            while ((read = mShellErr.read(buf, 0, buf.length)) != -1) {
                final String text = new String(buf, 0, read);
                mHandler.post(() -> { mOutput.append(text); scrollToBottom(); });
            }
        } catch (IOException e) {
            mHandler.post(() -> print("\n[stderr closed]"));
        }
    }

    // ── Ввод команд ──────────────────────────────────────────────────────────

    private void setupInput() {
        mInput.setOnEditorActionListener((v, actionId, event) -> {
            if (actionId == EditorInfo.IME_ACTION_DONE
             || (event != null && event.getKeyCode() == KeyEvent.KEYCODE_ENTER
                 && event.getAction() == KeyEvent.ACTION_DOWN)) {
                String cmd = mInput.getText().toString();
                mInput.setText("");
                executeCommand(cmd);
                return true;
            }
            return false;
        });

        // Навигация по истории кнопками Vol
    }

    private void executeCommand(String cmd) {
        if (cmd.isEmpty()) return;

        // Добавляем в историю
        if (!cmd.equals(mHistory.isEmpty() ? null : mHistory.get(mHistory.size() - 1))) {
            mHistory.add(cmd);
        }
        mHistoryIndex = mHistory.size();

        // Показываем введённую команду
        print(cmd + "\n");

        if ("exit".equals(cmd.trim()) || "quit".equals(cmd.trim())) {
            finish();
            return;
        }

        if ("clear".equals(cmd.trim())) {
            mOutput.setText("");
            print("$ ");
            return;
        }

        // Отправляем в shell
        try {
            if (mShellIn != null) {
                mShellIn.write((cmd + "\n").getBytes());
                mShellIn.flush();
            }
        } catch (IOException e) {
            print("✗ " + e.getMessage() + "\n$ ");
        }
    }

    // ── Утилиты ──────────────────────────────────────────────────────────────

    private void print(final String text) {
        mOutput.append(text);
        scrollToBottom();
    }

    private void scrollToBottom() {
        mScroll.post(() -> mScroll.fullScroll(View.FOCUS_DOWN));
    }

    @Override
    protected void onDestroy() {
        super.onDestroy();
        if (mShell != null) {
            try {
                if (mShellIn != null) mShellIn.close();
                mShell.destroy();
            } catch (IOException e) {
                android.util.Log.w("RGTerminal", "Shell close error: " + e.getMessage());
            }
        }
    }

    @Override
    public void onBackPressed() {
        // Подтверждение выхода из терминала
        new android.app.AlertDialog.Builder(this)
            .setTitle("Закрыть терминал?")
            .setPositiveButton("Да", (d, w) -> finish())
            .setNegativeButton("Нет", null)
            .show();
    }
}
