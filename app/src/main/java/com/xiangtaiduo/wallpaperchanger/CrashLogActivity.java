package com.xiangtaiduo.wallpaperchanger;

import android.os.Bundle;
import android.view.LayoutInflater;
import android.view.View;
import android.view.ViewGroup;
import android.widget.TextView;

import androidx.annotation.NonNull;
import androidx.appcompat.app.AlertDialog;
import androidx.appcompat.app.AppCompatActivity;
import androidx.recyclerview.widget.LinearLayoutManager;
import androidx.recyclerview.widget.RecyclerView;

import java.io.BufferedReader;
import java.io.File;
import java.io.FileInputStream;
import java.io.InputStreamReader;
import java.nio.charset.StandardCharsets;
import java.text.SimpleDateFormat;
import java.util.ArrayList;
import java.util.Date;
import java.util.List;
import java.util.Locale;

/**
 * Lists persisted crash dumps. Each row shows the timestamp and a short
 * reason; tapping a row reveals the full stack-trace in a dialog with a
 * "Copy" button. A "Clear" action in the toolbar wipes all logs.
 */
public class CrashLogActivity extends AppCompatActivity {

    private CrashAdapter adapter;

    @Override
    protected void onCreate(Bundle savedInstanceState) {
        super.onCreate(savedInstanceState);
        setContentView(R.layout.activity_crash_log);
        setTitle(R.string.crash_log_title);

        RecyclerView list = findViewById(R.id.recyclerCrash);
        TextView empty = findViewById(R.id.textCrashEmpty);

        list.setLayoutManager(new LinearLayoutManager(this));
        adapter = new CrashAdapter(this::showCrash);
        list.setAdapter(adapter);

        findViewById(R.id.buttonCrashClear).setOnClickListener(v -> {
            new AlertDialog.Builder(this)
                    .setTitle(R.string.crash_clear_title)
                    .setMessage(R.string.crash_clear_message)
                    .setNegativeButton(R.string.dialog_cancel, null)
                    .setPositiveButton(R.string.dialog_ok, (d, w) -> {
                        CrashHandler.clearAll(this);
                        refresh(empty);
                    })
                    .show();
        });

        refresh(empty);
    }

    private void refresh(TextView empty) {
        List<File> files = CrashHandler.listCrashFiles(this);
        adapter.submit(files);
        empty.setVisibility(files.isEmpty() ? View.VISIBLE : View.GONE);
    }

    private void showCrash(File file) {
        String content = readFile(file);
        String reason = extractReason(content);
        new AlertDialog.Builder(this)
                .setTitle(reason)
                .setMessage(content)
                .setPositiveButton(R.string.dialog_ok, null)
                .setNeutralButton(R.string.crash_copy, (d, w) -> {
                    android.content.ClipboardManager cm =
                            (android.content.ClipboardManager) getSystemService(CLIPBOARD_SERVICE);
                    cm.setPrimaryClip(android.content.ClipData.newPlainText("crash", content));
                })
                .show();
    }

    private static String readFile(File file) {
        StringBuilder sb = new StringBuilder();
        try (FileInputStream fis = new FileInputStream(file);
             InputStreamReader isr = new InputStreamReader(fis, StandardCharsets.UTF_8);
             BufferedReader br = new BufferedReader(isr)) {
            String line;
            while ((line = br.readLine()) != null) {
                sb.append(line).append('\n');
            }
        } catch (Exception ignored) {
        }
        return sb.toString();
    }

    private static String extractReason(String content) {
        // First non-header line that looks like "java.lang.X: msg" or "Caused by: ..."
        for (String raw : content.split("\n")) {
            String line = raw.trim();
            if (line.isEmpty()) continue;
            if (line.startsWith("Time:") || line.startsWith("Thread:")
                    || line.startsWith("App:") || line.startsWith("Version:")
                    || line.startsWith("Device:") || line.startsWith("Android:")) {
                continue;
            }
            // Trim very long messages for the title
            if (line.length() > 80) line = line.substring(0, 77) + "...";
            return line;
        }
        return "Crash";
    }

    private static final class CrashAdapter extends RecyclerView.Adapter<CrashAdapter.VH> {
        private final List<File> items = new ArrayList<>();
        private final OnClick click;

        interface OnClick { void onClick(File file); }

        CrashAdapter(OnClick click) { this.click = click; }

        void submit(List<File> files) {
            items.clear();
            items.addAll(files);
            notifyDataSetChanged();
        }

        @NonNull
        @Override
        public VH onCreateViewHolder(@NonNull ViewGroup parent, int viewType) {
            View v = LayoutInflater.from(parent.getContext())
                    .inflate(R.layout.item_crash_log, parent, false);
            return new VH(v);
        }

        @Override
        public void onBindViewHolder(@NonNull VH h, int position) {
            File f = items.get(position);
            // Filename pattern: yyyyMMdd-HHmmss-SSS.txt
            String name = f.getName();
            String time = name.length() >= 15 ? name.substring(0, 15) : name;
            try {
                SimpleDateFormat in = new SimpleDateFormat("yyyyMMdd-HHmmss", Locale.US);
                SimpleDateFormat out = new SimpleDateFormat("yyyy-MM-dd HH:mm:ss", Locale.getDefault());
                Date d = in.parse(time);
                h.textTime.setText(d != null ? out.format(d) : name);
            } catch (Exception e) {
                h.textTime.setText(name);
            }
            String content = readFile(f);
            String reason = extractReason(content);
            h.textReason.setText(reason);
            h.textSize.setText(formatSize(f.length()));
            h.itemView.setOnClickListener(v -> click.onClick(f));
        }

        private static String formatSize(long bytes) {
            if (bytes < 1024) return bytes + " B";
            if (bytes < 1024 * 1024) return (bytes / 1024) + " KB";
            return String.format(Locale.US, "%.1f MB", bytes / 1024.0 / 1024.0);
        }

        @Override
        public int getItemCount() { return items.size(); }

        static final class VH extends RecyclerView.ViewHolder {
            final TextView textTime;
            final TextView textReason;
            final TextView textSize;

            VH(View itemView) {
                super(itemView);
                textTime = itemView.findViewById(R.id.textCrashTime);
                textReason = itemView.findViewById(R.id.textCrashReason);
                textSize = itemView.findViewById(R.id.textCrashSize);
            }
        }
    }
}
