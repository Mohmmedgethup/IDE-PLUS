package com.mohammed.ideplus;

import android.app.Activity;
import android.os.Bundle;
import android.graphics.Color;
import android.text.Editable;
import android.text.Spannable;
import android.text.TextWatcher;
import android.text.style.ForegroundColorSpan;
import android.view.Gravity;
import android.widget.ArrayAdapter;
import android.widget.AutoCompleteTextView;
import android.widget.HorizontalScrollView;
import android.widget.LinearLayout;
import android.widget.TextView;
import android.widget.Toast;
import java.io.File;
import java.io.FileInputStream;
import java.io.FileOutputStream;
import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.Map;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

public class EditorActivity extends Activity {
    public static final String EXTRA_FILE_PATH = "com.mohammed.ideplus.FILE_PATH";
    public static final String EXTRA_PROJECT_ROOT = "com.mohammed.ideplus.PROJECT_ROOT";

    private AutoCompleteTextView codeEditor;
    private LinearLayout tabBar;
    private TextView filenameLabel;
    private TextView wrapButton;
    private File projectRoot;
    private final ArrayList<File> openFiles = new ArrayList<>();
    private final Map<String, String> buffers = new HashMap<>();
    private int activeIndex = -1;
    private boolean highlighting;
    private boolean wordWrap = true;

    private static final int COLOR_KEYWORD = Color.rgb(192, 132, 252);
    private static final int COLOR_STRING = Color.rgb(134, 239, 172);
    private static final int COLOR_COMMENT = Color.rgb(148, 163, 184);
    private static final int COLOR_NUMBER = Color.rgb(251, 191, 36);
    private static final int COLOR_TAG = Color.rgb(96, 165, 250);
    private static final int COLOR_DEFAULT = Color.rgb(226, 232, 240);

    @Override protected void onCreate(Bundle state) {
        super.onCreate(state);
        if (!openFromIntent(getIntent())) {
            Toast.makeText(this, "Open a file from Project Explorer first.", Toast.LENGTH_LONG).show();
            finish();
            return;
        }
        createScreen();
        loadActiveFile();
        installSyntaxHighlighting();
    }

    @Override protected void onNewIntent(android.content.Intent intent) {
        super.onNewIntent(intent);
        setIntent(intent);
        if (openFromIntent(intent)) {
            renderTabs();
            loadActiveFile();
        }
    }

    private boolean openFromIntent(android.content.Intent intent) {
        String path = intent.getStringExtra(EXTRA_FILE_PATH);
        String root = intent.getStringExtra(EXTRA_PROJECT_ROOT);
        if (path == null || root == null) return false;
        try {
            File requestedRoot = new File(root).getCanonicalFile();
            if (projectRoot != null && !projectRoot.equals(requestedRoot)) return false;
            projectRoot = requestedRoot;
            File requested = new File(path).getCanonicalFile();
            String prefix = projectRoot.getPath() + File.separator;
            if (!requested.getPath().startsWith(prefix) || !requested.isFile()) return false;
            saveCurrentBuffer();
            int existing = indexOf(requested);
            if (existing >= 0) activeIndex = existing;
            else {
                openFiles.add(requested);
                activeIndex = openFiles.size() - 1;
            }
            return true;
        } catch (IOException e) {
            return false;
        }
    }

    private int indexOf(File file) {
        for (int i = 0; i < openFiles.size(); i++) {
            if (openFiles.get(i).equals(file)) return i;
        }
        return -1;
    }

    private File activeFile() {
        return activeIndex >= 0 && activeIndex < openFiles.size() ? openFiles.get(activeIndex) : null;
    }

    private void createScreen() {
        LinearLayout page = new LinearLayout(this);
        page.setOrientation(LinearLayout.VERTICAL);
        page.setPadding(dp(8), dp(8), dp(8), dp(8));
        page.setBackgroundColor(Color.rgb(11, 18, 32));

        LinearLayout toolbar = new LinearLayout(this);
        toolbar.setGravity(Gravity.CENTER_VERTICAL);
        TextView back = label("‹", 27, Color.rgb(59, 130, 246), true);
        toolbar.addView(back, new LinearLayout.LayoutParams(dp(34), dp(46)));
        back.setOnClickListener(v -> finish());

        filenameLabel = label("", 14, Color.WHITE, true);
        toolbar.addView(filenameLabel, new LinearLayout.LayoutParams(0, -2, 1));
        TextView open = label("OPEN", 11, Color.WHITE, true);
        open.setPadding(dp(7), dp(8), dp(7), dp(8));
        toolbar.addView(open);
        open.setOnClickListener(v -> showOpenFilesDialog());
        TextView save = label("SAVE", 12, Color.WHITE, true);
        save.setGravity(Gravity.CENTER);
        save.setPadding(dp(12), dp(9), dp(12), dp(9));
        save.setBackgroundColor(Color.rgb(37, 99, 235));
        toolbar.addView(save);
        save.setOnClickListener(v -> saveFile());

        wrapButton = label("WRAP", 11, Color.WHITE, true);
        wrapButton.setGravity(Gravity.CENTER);
        wrapButton.setPadding(dp(10), dp(9), dp(10), dp(9));
        toolbar.addView(wrapButton);
        wrapButton.setOnClickListener(v -> toggleWordWrap());
        page.addView(toolbar);

        HorizontalScrollView tabScroll = new HorizontalScrollView(this);
        tabScroll.setHorizontalScrollBarEnabled(false);
        tabBar = new LinearLayout(this);
        tabBar.setOrientation(LinearLayout.HORIZONTAL);
        tabScroll.addView(tabBar);
        LinearLayout.LayoutParams tabsParams = new LinearLayout.LayoutParams(-1, dp(44));
        tabsParams.topMargin = dp(5);
        page.addView(tabScroll, tabsParams);

        codeEditor = new AutoCompleteTextView(this);
        codeEditor.setGravity(Gravity.TOP | Gravity.START);
        codeEditor.setTextSize(14);
        codeEditor.setTypeface(android.graphics.Typeface.MONOSPACE);
        codeEditor.setTextColor(COLOR_DEFAULT);
        codeEditor.setHintTextColor(Color.rgb(100, 116, 139));
        codeEditor.setHint("// Write your code here");
        codeEditor.setPadding(dp(12), dp(12), dp(12), dp(12));
        codeEditor.setBackgroundColor(Color.rgb(15, 23, 42));
        codeEditor.setInputType(android.text.InputType.TYPE_CLASS_TEXT |
            android.text.InputType.TYPE_TEXT_FLAG_MULTI_LINE |
            android.text.InputType.TYPE_TEXT_FLAG_NO_SUGGESTIONS);
        codeEditor.setThreshold(1);
        codeEditor.setAdapter(new ArrayAdapter<String>(this,
            android.R.layout.simple_dropdown_item_1line, completionWords()));
        codeEditor.setHorizontallyScrolling(false);
        page.addView(codeEditor, new LinearLayout.LayoutParams(-1, 0, 1));
        setContentView(page);
    }

    private String[] completionWords() {
        return new String[] {
            "public", "private", "protected", "class", "interface", "enum", "void", "int",
            "String", "boolean", "return", "if", "else", "for", "while", "new", "this",
            "super", "static", "final", "package", "import", "extends", "implements",
            "Activity", "Bundle", "onCreate", "setContentView", "findViewById",
            "fun", "val", "var", "object", "override", "data", "when", "suspend",
            "android", "layout_width", "layout_height", "match_parent", "wrap_content",
            "orientation", "gravity", "text", "textSize", "id", "background", "padding"
        };
    }

    private void renderTabs() {
        if (tabBar == null) return;
        tabBar.removeAllViews();
        for (int i = 0; i < openFiles.size(); i++) {
            final int index = i;
            boolean selected = i == activeIndex;
            TextView tab = label(openFiles.get(i).getName() + (selected ? "  ●" : ""),
                12, selected ? Color.WHITE : Color.rgb(148, 163, 184), selected);
            tab.setGravity(Gravity.CENTER);
            tab.setPadding(dp(13), 0, dp(13), 0);
            tab.setBackgroundColor(selected ? Color.rgb(37, 58, 91) : Color.rgb(18, 28, 45));
            LinearLayout.LayoutParams p = new LinearLayout.LayoutParams(-2, dp(38));
            p.setMargins(dp(2), dp(3), dp(2), dp(3));
            tabBar.addView(tab, p);
            tab.setOnClickListener(v -> switchTo(index));
        }
    }

    private void showOpenFilesDialog() {
        ArrayList<File> files = new ArrayList<>();
        collectFiles(projectRoot, files);
        if (files.isEmpty()) {
            Toast.makeText(this, "No files found in this project.", Toast.LENGTH_SHORT).show();
            return;
        }
        String[] labels = new String[files.size()];
        for (int i = 0; i < files.size(); i++) {
            String relative = files.get(i).getAbsolutePath().substring(projectRoot.getAbsolutePath().length());
            labels[i] = relative.replace(File.separator, " / ");
        }
        new android.app.AlertDialog.Builder(this)
            .setTitle("Open project file")
            .setItems(labels, (dialog, which) -> openInTab(files.get(which)))
            .setNegativeButton("Cancel", null)
            .show();
    }

    private void collectFiles(File directory, ArrayList<File> result) {
        File[] children = directory.listFiles();
        if (children == null) return;
        java.util.Arrays.sort(children, (a, b) -> a.getName().compareToIgnoreCase(b.getName()));
        for (File child : children) {
            if (child.isDirectory()) collectFiles(child, result);
            else if (!child.getName().equals(".ideplus-project") && child.length() <= 2 * 1024 * 1024)
                result.add(child);
        }
    }

    private void openInTab(File requested) {
        try {
            File file = requested.getCanonicalFile();
            String prefix = projectRoot.getCanonicalPath() + File.separator;
            if (!file.getPath().startsWith(prefix) || !file.isFile()) return;
            saveCurrentBuffer();
            int existing = indexOf(file);
            if (existing >= 0) activeIndex = existing;
            else {
                openFiles.add(file);
                activeIndex = openFiles.size() - 1;
            }
            renderTabs();
            loadActiveFile();
        } catch (IOException e) {
            Toast.makeText(this, "Cannot open file.", Toast.LENGTH_SHORT).show();
        }
    }

    private void switchTo(int index) {
        if (index < 0 || index >= openFiles.size() || index == activeIndex) return;
        saveCurrentBuffer();
        activeIndex = index;
        renderTabs();
        loadActiveFile();
    }

    private void loadActiveFile() {
        File file = activeFile();
        if (file == null || codeEditor == null) return;
        String text = buffers.get(file.getAbsolutePath());
        if (text == null) {
            try {
                FileInputStream in = new FileInputStream(file);
                try {
                    byte[] data = new byte[(int) file.length()];
                    int offset = 0;
                    while (offset < data.length) {
                        int count = in.read(data, offset, data.length - offset);
                        if (count < 0) break;
                        offset += count;
                    }
                    text = new String(data, 0, offset, StandardCharsets.UTF_8);
                } finally { in.close(); }
            } catch (IOException e) {
                text = "";
                Toast.makeText(this, "Could not read " + file.getName(), Toast.LENGTH_LONG).show();
            }
        }
        codeEditor.setText(text);
        filenameLabel.setText(file.getName());
        codeEditor.setSelection(codeEditor.length());
        highlight(codeEditor.getText());
    }

    private void saveCurrentBuffer() {
        File file = activeFile();
        if (file != null && codeEditor != null) {
            buffers.put(file.getAbsolutePath(), codeEditor.getText().toString());
        }
    }

    private void installSyntaxHighlighting() {
        codeEditor.addTextChangedListener(new TextWatcher() {
            @Override public void beforeTextChanged(CharSequence s, int start, int count, int after) { }
            @Override public void onTextChanged(CharSequence s, int start, int before, int count) { }
            @Override public void afterTextChanged(Editable editable) {
                saveCurrentBuffer();
                if (!highlighting) highlight(editable);
            }
        });
    }

    private void highlight(Editable editable) {
        highlighting = true;
        try {
            ForegroundColorSpan[] old = editable.getSpans(0, editable.length(), ForegroundColorSpan.class);
            for (ForegroundColorSpan span : old) editable.removeSpan(span);
            String ext = extension(activeFile());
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
        } finally { highlighting = false; }
    }

    private void apply(Editable editable, String expression, int color) {
        Matcher matcher = Pattern.compile(expression).matcher(editable);
        while (matcher.find()) editable.setSpan(new ForegroundColorSpan(color),
            matcher.start(), matcher.end(), Spannable.SPAN_EXCLUSIVE_EXCLUSIVE);
    }

    private void saveFile() {
        File file = activeFile();
        if (file == null) return;
        saveCurrentBuffer();
        try {
            String prefix = projectRoot.getCanonicalPath() + File.separator;
            if (!file.getCanonicalPath().startsWith(prefix)) throw new IOException("Invalid file location.");
            FileOutputStream out = new FileOutputStream(file, false);
            try { out.write(buffers.get(file.getAbsolutePath()).getBytes(StandardCharsets.UTF_8)); }
            finally { out.close(); }
            Toast.makeText(this, "Saved " + file.getName(), Toast.LENGTH_SHORT).show();
        } catch (IOException e) {
            Toast.makeText(this, "Save failed: " + e.getMessage(), Toast.LENGTH_LONG).show();
        }
    }

    private void toggleWordWrap() {
        wordWrap = !wordWrap;
        codeEditor.setHorizontallyScrolling(!wordWrap);
        wrapButton.setText(wordWrap ? "WRAP" : "H-SCROLL");
    }

    private String extension(File file) {
        if (file == null) return "";
        String name = file.getName();
        int dot = name.lastIndexOf('.');
        return dot < 0 ? "" : name.substring(dot + 1).toLowerCase(java.util.Locale.US);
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
