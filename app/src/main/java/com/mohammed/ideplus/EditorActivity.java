package com.mohammed.ideplus;

import android.app.Activity;
import android.os.Bundle;
import android.graphics.Color;
import android.text.Editable;
import android.text.Spannable;
import android.text.TextWatcher;
import android.text.style.ForegroundColorSpan;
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
import java.util.regex.Matcher;
import java.util.regex.Pattern;

public class EditorActivity extends Activity {
    public static final String EXTRA_FILE_PATH = "com.mohammed.ideplus.FILE_PATH";
    public static final String EXTRA_PROJECT_ROOT = "com.mohammed.ideplus.PROJECT_ROOT";
    private EditText codeEditor;
    private File currentFile;
    private File projectRoot;
    private boolean highlighting;

    private static final int COLOR_KEYWORD = Color.rgb(192, 132, 252);
    private static final int COLOR_STRING = Color.rgb(134, 239, 172);
    private static final int COLOR_COMMENT = Color.rgb(148, 163, 184);
    private static final int COLOR_NUMBER = Color.rgb(251, 191, 36);
    private static final int COLOR_TAG = Color.rgb(96, 165, 250);
    private static final int COLOR_DEFAULT = Color.rgb(226, 232, 240);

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
        installSyntaxHighlighting();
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

        TextView language = label(languageLabel(), 10, Color.rgb(96, 165, 250), true);
        language.setPadding(dp(4), 0, dp(4), dp(8));
        page.addView(language);

        codeEditor = new EditText(this);
        codeEditor.setGravity(Gravity.TOP | Gravity.START);
        codeEditor.setTextSize(14);
        codeEditor.setTypeface(android.graphics.Typeface.MONOSPACE);
        codeEditor.setTextColor(COLOR_DEFAULT);
        codeEditor.setHintTextColor(Color.rgb(100, 116, 139));
        codeEditor.setHint("// Write your code here");
        codeEditor.setPadding(dp(14), dp(14), dp(14), dp(14));
        codeEditor.setBackgroundColor(Color.rgb(15, 23, 42));
        codeEditor.setInputType(android.text.InputType.TYPE_CLASS_TEXT |
            android.text.InputType.TYPE_TEXT_FLAG_MULTI_LINE |
            android.text.InputType.TYPE_TEXT_FLAG_NO_SUGGESTIONS);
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

    private void installSyntaxHighlighting() {
        codeEditor.addTextChangedListener(new TextWatcher() {
            @Override public void beforeTextChanged(CharSequence s, int start, int count, int after) { }
            @Override public void onTextChanged(CharSequence s, int start, int before, int count) { }
            @Override public void afterTextChanged(Editable editable) {
                if (!highlighting) highlight(editable);
            }
        });
        highlight(codeEditor.getText());
    }

    private void highlight(Editable editable) {
        highlighting = true;
        try {
            ForegroundColorSpan[] old = editable.getSpans(0, editable.length(), ForegroundColorSpan.class);
            for (ForegroundColorSpan span : old) editable.removeSpan(span);

            String ext = extension();
            if ("xml".equals(ext)) {
                apply(editable, "<[^>]+>", COLOR_TAG);
                apply(editable, "\\b[a-zA-Z_:][-a-zA-Z0-9_:.]*(?=\\s*=)", COLOR_KEYWORD);
                apply(editable, "\"(?:\\\\.|[^\"\\\\])*\"", COLOR_STRING);
                apply(editable, "<!--[\\s\\S]*?-->", COLOR_COMMENT);
            } else {
                String keywords = "class|interface|enum|public|private|protected|static|final|void|int|long|float|double|boolean|char|byte|short|new|return|if|else|for|while|do|switch|case|break|continue|try|catch|finally|throw|throws|extends|implements|this|super|null|true|false|package|import|var|val|fun|object|when|is|in|as|data|override|abstract|const|suspend|lateinit|companion";
                apply(editable, "\\b(" + keywords + ")\\b", COLOR_KEYWORD);
                apply(editable, "\"(?:\\\\.|[^\"\\\\])*\"|'(?:\\\\.|[^'\\\\])*'", COLOR_STRING);
                apply(editable, "//[^\\n]*|/\\*[\\s\\S]*?\\*/", COLOR_COMMENT);
                apply(editable, "\\b\\d+(?:\\.\\d+)?[fFlL]?\\b", COLOR_NUMBER);
            }
        } finally {
            highlighting = false;
        }
    }

    private void apply(Editable editable, String expression, int color) {
        Matcher matcher = Pattern.compile(expression).matcher(editable);
        while (matcher.find()) {
            editable.setSpan(new ForegroundColorSpan(color), matcher.start(), matcher.end(),
                Spannable.SPAN_EXCLUSIVE_EXCLUSIVE);
        }
    }

    private String extension() {
        String name = currentFile.getName();
        int dot = name.lastIndexOf('.');
        return dot < 0 ? "" : name.substring(dot + 1).toLowerCase(java.util.Locale.US);
    }

    private String languageLabel() {
        String ext = extension();
        if ("java".equals(ext)) return "JAVA";
        if ("kt".equals(ext) || "kts".equals(ext)) return "KOTLIN";
        if ("xml".equals(ext)) return "XML";
        if ("gradle".equals(ext)) return "GRADLE";
        return ext.isEmpty() ? "TEXT" : ext.toUpperCase(java.util.Locale.US);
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
