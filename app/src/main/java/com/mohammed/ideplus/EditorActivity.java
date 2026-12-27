package com.mohammed.ideplus;

import android.app.Activity;
import android.os.Bundle;
import android.graphics.Color;
import android.view.Gravity;
import android.widget.EditText;
import android.widget.LinearLayout;
import android.widget.TextView;
import android.widget.Toast;
import java.io.File;
import java.io.FileInputStream;
import java.io.FileOutputStream;
import java.io.IOException;
import java.nio.charset.StandardCharsets;

public class EditorActivity extends Activity {
    public static final String EXTRA_FILE_PATH = "com.mohammed.ideplus.FILE_PATH";
    public static final String EXTRA_PROJECT_ROOT = "com.mohammed.ideplus.PROJECT_ROOT";
    private EditText codeEditor;
    private File currentFile;
    private File projectRoot;

    @Override protected void onCreate(Bundle savedInstanceState) {
        super.onCreate(savedInstanceState);
        String path = getIntent().getStringExtra(EXTRA_FILE_PATH);
        String root = getIntent().getStringExtra(EXTRA_PROJECT_ROOT);
        if (path == null || root == null) {
            Toast.makeText(this, "Open a file from Project Explorer first.", Toast.LENGTH_LONG).show();
            finish();
            return;
        }
        try {
            currentFile = new File(path).getCanonicalFile();
            projectRoot = new File(root).getCanonicalFile();
            String prefix = projectRoot.getPath() + File.separator;
            if (!currentFile.getPath().startsWith(prefix) || !currentFile.isFile()) {
                throw new IOException("Invalid project file.");
            }
        } catch (IOException e) {
            Toast.makeText(this, "Cannot access this file.", Toast.LENGTH_LONG).show();
            finish();
            return;
        }
        createScreen();
        loadFile();
    }

    private void createScreen() {
        LinearLayout page = new LinearLayout(this);
        page.setOrientation(LinearLayout.VERTICAL);
        page.setPadding(dp(12), dp(12), dp(12), dp(12));
        page.setBackgroundColor(Color.rgb(11, 18, 32));

        LinearLayout toolbar = new LinearLayout(this);
        toolbar.setGravity(Gravity.CENTER_VERTICAL);
        TextView back = label("‹", 28, Color.rgb(59, 130, 246), true);
        toolbar.addView(back, new LinearLayout.LayoutParams(dp(42), dp(48)));
        back.setOnClickListener(v -> finish());

        TextView filename = label(currentFile.getName(), 15, Color.WHITE, true);
        toolbar.addView(filename, new LinearLayout.LayoutParams(0, -2, 1));
        TextView save = label("SAVE", 13, Color.WHITE, true);
        save.setGravity(Gravity.CENTER);
        save.setPadding(dp(16), dp(9), dp(16), dp(9));
        save.setBackgroundColor(Color.rgb(37, 99, 235));
        toolbar.addView(save);
        save.setOnClickListener(v -> saveFile());
        page.addView(toolbar);

        TextView location = label(relativePath(), 11, Color.rgb(148, 163, 184), false);
        location.setPadding(dp(4), dp(8), dp(4), dp(8));
        page.addView(location);

        codeEditor = new EditText(this);
        codeEditor.setGravity(Gravity.TOP | Gravity.START);
        codeEditor.setTextSize(14);
        codeEditor.setTypeface(android.graphics.Typeface.MONOSPACE);
        codeEditor.setTextColor(Color.rgb(226, 232, 240));
        codeEditor.setHintTextColor(Color.rgb(100, 116, 139));
        codeEditor.setHint("// Write your code here");
        codeEditor.setPadding(dp(14), dp(14), dp(14), dp(14));
        codeEditor.setBackgroundColor(Color.rgb(15, 23, 42));
        codeEditor.setInputType(android.text.InputType.TYPE_CLASS_TEXT |
            android.text.InputType.TYPE_TEXT_FLAG_MULTI_LINE |
            android.text.InputType.TYPE_TEXT_FLAG_NO_SUGGESTIONS |
            android.text.InputType.TYPE_TEXT_FLAG_CAP_SENTENCES);
        page.addView(codeEditor, new LinearLayout.LayoutParams(-1, 0, 1));
        setContentView(page);
    }

    private void loadFile() {
        try {
            FileInputStream in = new FileInputStream(currentFile);
            try {
                byte[] data = new byte[(int) currentFile.length()];
                int offset = 0;
                while (offset < data.length) {
                    int count = in.read(data, offset, data.length - offset);
                    if (count < 0) break;
                    offset += count;
                }
                codeEditor.setText(new String(data, 0, offset, StandardCharsets.UTF_8));
            } finally { in.close(); }
        } catch (IOException e) {
            Toast.makeText(this, "Could not read file: " + e.getMessage(), Toast.LENGTH_LONG).show();
        }
    }

    private void saveFile() {
        try {
            String prefix = projectRoot.getCanonicalPath() + File.separator;
            if (!currentFile.getCanonicalPath().startsWith(prefix)) throw new IOException("Invalid file location.");
            FileOutputStream out = new FileOutputStream(currentFile, false);
            try { out.write(codeEditor.getText().toString().getBytes(StandardCharsets.UTF_8)); }
            finally { out.close(); }
            Toast.makeText(this, "Saved " + currentFile.getName(), Toast.LENGTH_SHORT).show();
        } catch (IOException e) {
            Toast.makeText(this, "Save failed: " + e.getMessage(), Toast.LENGTH_LONG).show();
        }
    }

    private String relativePath() {
        String path = currentFile.getAbsolutePath().substring(projectRoot.getAbsolutePath().length());
        return path.replace(File.separator, " / ");
    }

    private TextView label(String value, int size, int color, boolean bold) {
        TextView view = new TextView(this);
        view.setText(value);
        view.setTextSize(size);
        view.setTextColor(color);
        if (bold) view.setTypeface(android.graphics.Typeface.DEFAULT, android.graphics.Typeface.BOLD);
        return view;
    }

    private int dp(int value) {
        return (int) (value * getResources().getDisplayMetrics().density + 0.5f);
    }
}
