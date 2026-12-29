package com.mohammed.ideplus;

import android.app.Activity;
import android.content.Intent;
import android.os.Bundle;
import android.graphics.Color;
import android.text.Editable;
import android.text.Spannable;
import android.text.TextWatcher;
import android.text.style.ForegroundColorSpan;
import android.view.Gravity;
import android.view.View;
import android.widget.ArrayAdapter;
import android.widget.EditText;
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
import java.util.ArrayDeque;
import java.util.HashMap;
import java.util.HashSet;
import java.util.Map;
import java.util.Set;
import java.util.regex.Matcher;
import java.util.regex.Pattern;
import java.util.zip.ZipEntry;
import java.util.zip.ZipOutputStream;

public class EditorActivity extends Activity {
    public static final String EXTRA_FILE_PATH = "com.mohammed.ideplus.FILE_PATH";
    public static final String EXTRA_PROJECT_ROOT = "com.mohammed.ideplus.PROJECT_ROOT";
    public static final String EXTRA_INITIAL_FILES = "com.mohammed.ideplus.INITIAL_FILES";

    private AutoCompleteTextView codeEditor;
    private TextView lineNumbers;
    private LinearLayout tabBar;
    private TextView filenameLabel;
    private TextView wrapButton;
    private TextView undoButton;
    private TextView redoButton;
    private File projectRoot;
    private final ArrayList<File> openFiles = new ArrayList<>();
    private final Map<String, String> buffers = new HashMap<>();
    private final Set<String> expandedDirectories = new HashSet<>();
    private int activeIndex = -1;
    private boolean highlighting;
    private boolean wordWrap = true;
    private ArrayAdapter<String> completionAdapter;
    private String activeCompletionMode = "";
    private final ArrayDeque<String> undoHistory = new ArrayDeque<>();
    private final ArrayDeque<String> redoHistory = new ArrayDeque<>();
    private boolean suppressHistory;
    private String pendingHistoryText;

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
        renderTabs();
        loadActiveFile();
        installSyntaxHighlighting();
        getWindow().setSoftInputMode(android.view.WindowManager.LayoutParams.SOFT_INPUT_ADJUST_RESIZE);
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
            String prefix = projectRoot.getPath() + File.separator;
            String[] initial = intent.getStringArrayExtra(EXTRA_INITIAL_FILES);
            ArrayList<File> requestedFiles = new ArrayList<>();
            if (initial != null) {
                for (String item : initial) {
                    if (item == null) continue;
                    File candidate = new File(item).getCanonicalFile();
                    if (candidate.getPath().startsWith(prefix) && candidate.isFile() &&
                        !requestedFiles.contains(candidate)) requestedFiles.add(candidate);
                }
            }
            File requested = new File(path).getCanonicalFile();
            if (!requested.getPath().startsWith(prefix) || !requested.isFile()) return false;
            if (!requestedFiles.contains(requested)) requestedFiles.add(0, requested);
            saveCurrentBuffer();
            for (File candidate : requestedFiles) {
                if (indexOf(candidate) < 0) openFiles.add(candidate);
            }
            activeIndex = indexOf(requested);
            return activeIndex >= 0;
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

    private android.widget.FrameLayout rootFrame;
    private LinearLayout drawerContent;
    private View drawerScrim;
    private File pendingTransfer;
    private boolean pendingMove;
    private File importTarget;

    private void createScreen() {
        rootFrame = new android.widget.FrameLayout(this);
        LinearLayout page = new LinearLayout(this);
        page.setOrientation(LinearLayout.VERTICAL);
        page.setPadding(dp(8), dp(8), dp(8), dp(8));
        page.setBackgroundColor(Color.rgb(11, 18, 32));

        LinearLayout toolbar = new LinearLayout(this);
        toolbar.setOrientation(LinearLayout.HORIZONTAL);
        // Keep the editor toolbar physically left-to-right even when the device language is Arabic.
        toolbar.setLayoutDirection(View.LAYOUT_DIRECTION_LTR);
        toolbar.setTextDirection(View.TEXT_DIRECTION_LTR);
        toolbar.setGravity(Gravity.LEFT | Gravity.CENTER_VERTICAL);
        TextView drawerButton = label("☰", 22, Color.WHITE, true);
        drawerButton.setGravity(Gravity.CENTER);
        toolbar.addView(drawerButton, new LinearLayout.LayoutParams(dp(42), dp(46)));
        drawerButton.setOnClickListener(v -> showDrawer());

        TextView back = label("‹", 27, Color.rgb(59, 130, 246), true);
        back.setGravity(Gravity.CENTER);
        toolbar.addView(back, new LinearLayout.LayoutParams(dp(36), dp(46)));
        back.setOnClickListener(v -> finish());

        filenameLabel = label("", 14, Color.WHITE, true);
        toolbar.addView(filenameLabel, new LinearLayout.LayoutParams(0, -2, 1));
        TextView save = label("SAVE", 12, Color.WHITE, true);
        save.setGravity(Gravity.CENTER);
        save.setPadding(dp(12), dp(9), dp(12), dp(9));
        save.setBackgroundColor(Color.rgb(37, 99, 235));
        toolbar.addView(save);
        save.setOnClickListener(v -> saveFile());

        undoButton = label("↶", 20, Color.WHITE, true);
        undoButton.setGravity(Gravity.CENTER);
        undoButton.setPadding(dp(7), dp(8), dp(7), dp(8));
        toolbar.addView(undoButton);
        undoButton.setOnClickListener(v -> undoEdit());

        redoButton = label("↷", 20, Color.WHITE, true);
        redoButton.setGravity(Gravity.CENTER);
        redoButton.setPadding(dp(7), dp(8), dp(7), dp(8));
        toolbar.addView(redoButton);
        redoButton.setOnClickListener(v -> redoEdit());
        updateUndoRedoButtons();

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
        LinearLayout.LayoutParams tabsParams = new LinearLayout.LayoutParams(-1, -2);
        tabsParams.topMargin = dp(5);
        page.addView(tabScroll, tabsParams);

        LinearLayout editorRow = new LinearLayout(this);
        editorRow.setOrientation(LinearLayout.HORIZONTAL);
        editorRow.setLayoutDirection(View.LAYOUT_DIRECTION_LTR);
        editorRow.setTextDirection(View.TEXT_DIRECTION_LTR);
        editorRow.setBackgroundColor(Color.rgb(15, 23, 42));
        lineNumbers = new TextView(this);
        lineNumbers.setText("1");
        lineNumbers.setTextColor(Color.rgb(100, 116, 139));
        lineNumbers.setTextSize(14);
        lineNumbers.setTypeface(android.graphics.Typeface.MONOSPACE);
        lineNumbers.setGravity(Gravity.TOP | Gravity.RIGHT);
        lineNumbers.setTextDirection(View.TEXT_DIRECTION_LTR);
        lineNumbers.setPadding(dp(8), dp(12), dp(8), dp(12));
        lineNumbers.setBackgroundColor(Color.rgb(15, 23, 42));
        editorRow.addView(lineNumbers, new LinearLayout.LayoutParams(dp(44), -1));

        codeEditor = new AutoCompleteTextView(this) {
            @Override protected void replaceText(CharSequence suggestion) {
                Editable editable = getText();
                int cursor = getSelectionStart();
                if (cursor < 0) cursor = editable.length();
                int start = cursor;
                while (start > 0) {
                    char ch = editable.charAt(start - 1);
                    if (Character.isLetterOrDigit(ch) || ch == '_' || ch == '$' || ch == ':') start--;
                    else break;
                }
                int end = Math.max(cursor, getSelectionEnd());
                String selected = suggestion.toString();
                editable.replace(start, end, selected);
                int afterWord = start + selected.length();
                boolean wordEnding = selected.length() > 0 &&
                    (Character.isLetterOrDigit(selected.charAt(selected.length() - 1)) ||
                     selected.charAt(selected.length() - 1) == '_' ||
                     selected.charAt(selected.length() - 1) == '$');
                if (wordEnding && (afterWord >= editable.length() ||
                    !Character.isWhitespace(editable.charAt(afterWord)))) {
                    editable.insert(afterWord, " ");
                    afterWord++;
                }
                setSelection(afterWord);
                dismissDropDown();
            }
            @Override protected void onScrollChanged(int l, int t, int oldl, int oldt) {
                super.onScrollChanged(l, t, oldl, oldt);
                if (lineNumbers != null) lineNumbers.scrollTo(0, t);
            }
        };
        // Source code must always use left-to-right direction, regardless of device language.
        codeEditor.setTextDirection(View.TEXT_DIRECTION_LTR);
        codeEditor.setLayoutDirection(View.LAYOUT_DIRECTION_LTR);
        codeEditor.setTextAlignment(View.TEXT_ALIGNMENT_GRAVITY);
        codeEditor.setGravity(Gravity.TOP | Gravity.LEFT);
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
        completionAdapter = new ArrayAdapter<String>(this,
            android.R.layout.simple_dropdown_item_1line, completionWords("java"));
        codeEditor.setAdapter(completionAdapter);
        codeEditor.setHorizontallyScrolling(false);
        codeEditor.setHorizontalScrollBarEnabled(true);
        codeEditor.setDropDownHeight(dp(180));
        codeEditor.setOnItemClickListener((parent, view, position, id) -> {
            saveCurrentBuffer();
            highlight(codeEditor.getText());
        });
        codeEditor.setOnKeyListener((v, keyCode, event) -> {
            if (keyCode == android.view.KeyEvent.KEYCODE_ENTER &&
                event.getAction() == android.view.KeyEvent.ACTION_DOWN) {
                codeEditor.dismissDropDown();
                Editable editable = codeEditor.getText();
                int cursor = Math.max(0, codeEditor.getSelectionStart());
                int lineStart = cursor;
                while (lineStart > 0 && editable.charAt(lineStart - 1) != '\n') lineStart--;
                int indentEnd = lineStart;
                while (indentEnd < editable.length()) {
                    char ch = editable.charAt(indentEnd);
                    if (ch == ' ' || ch == '\t') indentEnd++;
                    else break;
                }
                String indent = editable.subSequence(lineStart, indentEnd).toString();
                boolean betweenBraces = cursor > 0 && cursor < editable.length() &&
                    editable.charAt(cursor - 1) == '{' && editable.charAt(cursor) == '}';
                String insertion;
                int newCursor;
                if (betweenBraces) {
                    insertion = "\n" + indent + "    " + "\n" + indent;
                    newCursor = cursor + 1 + indent.length() + 4;
                } else {
                    insertion = "\n" + indent;
                    newCursor = cursor + insertion.length();
                }
                editable.insert(cursor, insertion);
                codeEditor.setSelection(newCursor);
                saveCurrentBuffer();
                return true;
            }
            return false;
        });
        editorRow.addView(codeEditor, new LinearLayout.LayoutParams(0, -1, 1));
        page.addView(editorRow, new LinearLayout.LayoutParams(-1, 0, 1));
        addSymbolBar(page);
        rootFrame.addView(page, new android.widget.FrameLayout.LayoutParams(-1, -1));

        drawerScrim = new View(this);
        drawerScrim.setBackgroundColor(0x99000000);
        drawerScrim.setVisibility(View.GONE);
        rootFrame.addView(drawerScrim, new android.widget.FrameLayout.LayoutParams(-1, -1));
        drawerScrim.setOnClickListener(v -> hideDrawer());

        android.widget.ScrollView drawerScroll = new android.widget.ScrollView(this);
        drawerScroll.setFillViewport(true);
        drawerContent = new LinearLayout(this);
        drawerContent.setOrientation(LinearLayout.VERTICAL);
        drawerContent.setPadding(dp(14), dp(18), dp(10), dp(20));
        drawerContent.setBackgroundColor(Color.rgb(17, 27, 45));
        drawerScroll.addView(drawerContent);
        android.widget.FrameLayout.LayoutParams drawerParams =
            new android.widget.FrameLayout.LayoutParams(dp(300), -1, Gravity.LEFT);
        drawerScroll.setVisibility(View.GONE);
        rootFrame.addView(drawerScroll, drawerParams);
        drawerScroll.setTag("IDEPLUS_DRAWER");
        drawerContent.setTag(drawerScroll);
        setContentView(rootFrame);
    }

    private void showDrawer() {
        android.view.View drawer = (android.view.View) drawerContent.getTag();
        drawerContent.removeAllViews();
        TextView heading = label("PROJECT FILES", 16, Color.WHITE, true);
        heading.setPadding(dp(8), dp(4), dp(8), dp(14));
        drawerContent.addView(heading);
        TextView root = label("⌂  " + projectRoot.getName(), 14, Color.rgb(96,165,250), true);
        root.setPadding(dp(8), dp(10), dp(8), dp(10));
        drawerContent.addView(root);
        root.setOnClickListener(v -> { hideDrawer(); });
        addTreeEntries(projectRoot, drawerContent, 0);
        boolean opening = drawer.getVisibility() != View.VISIBLE;
        drawer.animate().cancel();
        drawerScrim.animate().cancel();
        drawer.setVisibility(View.VISIBLE);
        drawer.bringToFront();
        drawerScrim.setVisibility(View.VISIBLE);
        if (opening) {
            drawer.setTranslationX(-dp(300));
            drawerScrim.setAlpha(0f);
            drawer.animate().translationX(0f).setDuration(460)
                .setInterpolator(new android.view.animation.DecelerateInterpolator(1.5f))
                .start();
            drawerScrim.animate().alpha(1f).setDuration(380).start();
        } else {
            drawer.setTranslationX(0f);
            drawerScrim.setAlpha(1f);
        }
    }

    private void hideDrawer() {
        android.view.View drawer = (android.view.View) drawerContent.getTag();
        if (drawer.getVisibility() != View.VISIBLE) return;
        drawer.animate().cancel();
        drawerScrim.animate().cancel();
        drawer.animate().translationX(-dp(300)).setDuration(420)
            .setInterpolator(new android.view.animation.AccelerateInterpolator(1.2f))
            .withEndAction(() -> {
                drawer.setVisibility(View.GONE);
                drawer.setTranslationX(0f);
            }).start();
        drawerScrim.animate().alpha(0f).setDuration(320)
            .withEndAction(() -> {
                drawerScrim.setVisibility(View.GONE);
                drawerScrim.setAlpha(1f);
            }).start();
    }

    private void addTreeEntries(File directory, LinearLayout parent, int depth) {
        File[] children = directory.listFiles();
        if (children == null) return;
        java.util.Arrays.sort(children, (a,b) -> {
            if (a.isDirectory() != b.isDirectory()) return a.isDirectory() ? -1 : 1;
            return a.getName().compareToIgnoreCase(b.getName());
        });
        for (File child : children) {
            if (child.getName().equals(".ideplus-project") || child.getName().equals(".git")) continue;
            LinearLayout row = new LinearLayout(this);
            row.setGravity(Gravity.CENTER_VERTICAL);
            row.setPadding(dp(5 + depth * 12), dp(8), dp(5), dp(8));
            row.setBackgroundColor(Color.TRANSPARENT);
            String icon = child.isDirectory() ? "📁" : fileIcon(child);
            TextView name = label(icon + "  " + child.getName(), 13,
                child.isDirectory() ? Color.rgb(191,219,254) : Color.rgb(226,232,240), false);
            row.addView(name, new LinearLayout.LayoutParams(-1, -2));
            parent.addView(row);
            row.setOnClickListener(v -> {
                if (child.isDirectory()) {
                    Object tag = row.getTag();
                    if (tag instanceof LinearLayout) {
                        parent.removeView((LinearLayout) tag);
                        row.setTag(null);
                        expandedDirectories.remove(child.getAbsolutePath());
                    } else {
                        int index = parent.indexOfChild(row);
                        LinearLayout nested = new LinearLayout(this);
                        nested.setOrientation(LinearLayout.VERTICAL);
                        parent.addView(nested, index + 1);
                        row.setTag(nested);
                        expandedDirectories.add(child.getAbsolutePath());
                        addTreeEntries(child, nested, depth + 1);
                    }
                } else {
                    hideDrawer();
                    openInTab(child);
                }
            });
            if (child.isDirectory() && expandedDirectories.contains(child.getAbsolutePath())) {
                LinearLayout nested = new LinearLayout(this);
                nested.setOrientation(LinearLayout.VERTICAL);
                int index = parent.indexOfChild(row);
                parent.addView(nested, index + 1);
                row.setTag(nested);
                addTreeEntries(child, nested, depth + 1);
            }
            row.setOnLongClickListener(v -> {
                if (pendingTransfer != null) {
                    startFileDrag(row);
                } else showFileActions(child);
                return true;
            });
            row.setOnDragListener((v,event) -> {
                if (child.isDirectory() && event.getAction() == android.view.DragEvent.ACTION_DRAG_STARTED)
                    return true;
                if (child.isDirectory() && event.getAction() == android.view.DragEvent.ACTION_DRAG_ENTERED) {
                    row.setBackgroundColor(Color.rgb(37, 99, 235)); return true;
                }
                if (child.isDirectory() && event.getAction() == android.view.DragEvent.ACTION_DRAG_EXITED) {
                    row.setBackgroundColor(Color.TRANSPARENT); return true;
                }
                if (child.isDirectory() && event.getAction() == android.view.DragEvent.ACTION_DROP) {
                    row.setBackgroundColor(Color.TRANSPARENT);
                    completeTransfer(child);
                    return true;
                }
                return true;
            });
        }
    }

    private String fileIcon(File file) {
        String ext = extension(file);
        if ("java".equals(ext)) return "☕";
        if ("kt".equals(ext) || "kts".equals(ext)) return "🟣";
        if ("xml".equals(ext)) return "◇";
        if ("json".equals(ext)) return "{}";
        if ("txt".equals(ext) || "md".equals(ext)) return "▤";
        if ("gradle".equals(ext)) return "🐘";
        return "📄";
    }

    private void showFileActions(File target) {
        String[] options = {"New", "Rename", "Duplicate", "Copy (drag)", "Move (drag)",
            "Import", "Export", "Share", "Delete", "Copy path"};
        new android.app.AlertDialog.Builder(this).setTitle(target.getName())
            .setItems(options, (dialog, which) -> {
                switch (which) {
                    case 0: showNewComponentDialog(target.isDirectory() ? target : target.getParentFile()); break;
                    case 1: renameFile(target); break;
                    case 2: duplicateFile(target); break;
                    case 3: pendingTransfer = target; pendingMove = false; showDrawer();
                        Toast.makeText(this, "Long-press this item, then drag it onto a folder.", Toast.LENGTH_LONG).show(); break;
                    case 4: pendingTransfer = target; pendingMove = true; showDrawer();
                        Toast.makeText(this, "Long-press this item, then drag it onto a folder.", Toast.LENGTH_LONG).show(); break;
                    case 5: chooseImportTarget(target.isDirectory() ? target : target.getParentFile()); break;
                    case 6: exportFile(target); break;
                    case 7: shareFile(target); break;
                    case 8: deleteFile(target); break;
                    case 9: android.content.ClipboardManager cm = (android.content.ClipboardManager)getSystemService(CLIPBOARD_SERVICE);
                        cm.setPrimaryClip(android.content.ClipData.newPlainText("File path", target.getAbsolutePath()));
                        Toast.makeText(this, "Path copied", Toast.LENGTH_SHORT).show(); break;
                }
            }).show();
    }

    private void startFileDrag(View row) {
        if (pendingTransfer == null) return;
        android.content.ClipData data = android.content.ClipData.newPlainText("IDE PLUS file", pendingTransfer.getAbsolutePath());
        android.view.View.DragShadowBuilder shadow = new android.view.View.DragShadowBuilder(row);
        if (android.os.Build.VERSION.SDK_INT >= 24)
            row.startDragAndDrop(data, shadow, null, 0);
        else row.startDrag(data, shadow, null, 0);
    }

    private void completeTransfer(File destination) {
        if (pendingTransfer == null) return;
        try {
            File source = pendingTransfer.getCanonicalFile();
            File dest = new File(destination, source.getName()).getCanonicalFile();
            ensureInsideProject(dest);
            if (dest.equals(source) || dest.getPath().startsWith(source.getPath() + File.separator))
                throw new IOException("Cannot place a folder inside itself.");
            if (dest.exists()) throw new IOException("A file with this name already exists.");
            if (pendingMove) {
                if (!source.renameTo(dest)) {
                    copyRecursively(source, dest);
                    deleteRecursively(source);
                }
            } else copyRecursively(source, dest);
            pendingTransfer = null;
            Toast.makeText(this, pendingMove ? "Moved" : "Copied", Toast.LENGTH_SHORT).show();
            showDrawer();
        } catch (Exception e) {
            Toast.makeText(this, "Transfer failed: " + e.getMessage(), Toast.LENGTH_LONG).show();
        }
    }

    private void ensureInsideProject(File file) throws IOException {
        String prefix = projectRoot.getCanonicalPath() + File.separator;
        if (!file.getCanonicalPath().startsWith(prefix)) throw new IOException("Outside project.");
    }

    private void copyRecursively(File source, File destination) throws IOException {
        if (source.isDirectory()) {
            if (!destination.mkdirs() && !destination.isDirectory()) throw new IOException("Cannot create folder.");
            File[] children = source.listFiles();
            if (children != null) for (File child : children)
                copyRecursively(child, new File(destination, child.getName()));
        } else {
            java.io.InputStream in = new java.io.FileInputStream(source);
            java.io.OutputStream out = new java.io.FileOutputStream(destination);
            try { byte[] buffer = new byte[8192]; int n; while ((n=in.read(buffer))>0) out.write(buffer,0,n); }
            finally { in.close(); out.close(); }
        }
    }

    private void deleteRecursively(File file) throws IOException {
        if (file.isDirectory()) {
            File[] children = file.listFiles();
            if (children != null) for (File child : children) deleteRecursively(child);
        }
        if (!file.delete()) throw new IOException("Cannot delete " + file.getName());
    }

    private void renameFile(File target) {
        EditText input = new EditText(this); input.setSingleLine(true); input.setText(target.getName());
        new android.app.AlertDialog.Builder(this).setTitle("Rename")
            .setView(input).setNegativeButton("Cancel", null)
            .setPositiveButton("Rename", (d,w) -> {
                String name=input.getText().toString().trim();
                if (name.isEmpty() || name.contains("/") || name.contains("\\") || name.equals(".") || name.equals("..")) return;
                File dest=new File(target.getParentFile(),name);
                if (dest.exists()) { Toast.makeText(this,"Name already exists",Toast.LENGTH_SHORT).show(); return; }
                if (target.renameTo(dest)) {
                    int index=indexOf(target); if(index>=0) openFiles.set(index,dest);
                    String old=target.getAbsolutePath(); String value=buffers.remove(old);
                    if(value!=null) buffers.put(dest.getAbsolutePath(),value);
                    renderTabs(); showDrawer();
                } else Toast.makeText(this,"Rename failed",Toast.LENGTH_SHORT).show();
            }).show();
    }

    private void duplicateFile(File target) {
        File dest = new File(target.getParentFile(), target.getName() + " copy");
        int n=2; while(dest.exists()) dest=new File(target.getParentFile(),target.getName()+" copy "+(n++));
        try { copyRecursively(target,dest); showDrawer(); }
        catch(Exception e) { Toast.makeText(this,"Duplicate failed: "+e.getMessage(),Toast.LENGTH_LONG).show(); }
    }

    private void deleteFile(File target) {
        new android.app.AlertDialog.Builder(this).setTitle("Delete " + target.getName() + "?")
            .setMessage("This action cannot be undone.")
            .setNegativeButton("Cancel",null).setPositiveButton("Delete",(d,w)->{
                try {
                    deleteRecursively(target);
                    for(int i=openFiles.size()-1;i>=0;i--) if(openFiles.get(i).equals(target) ||
                        openFiles.get(i).getPath().startsWith(target.getPath()+File.separator)) openFiles.remove(i);
                    ArrayList<String> removeKeys = new ArrayList<>();
                    for (String key : buffers.keySet()) if (key.equals(target.getAbsolutePath()) ||
                        key.startsWith(target.getAbsolutePath()+File.separator)) removeKeys.add(key);
                    for (String key : removeKeys) buffers.remove(key);
                    if(activeIndex>=openFiles.size()) activeIndex=openFiles.size()-1;
                    renderTabs(); if(activeFile()!=null) loadActiveFile(); else { codeEditor.setText(""); filenameLabel.setText("No file"); }
                    showDrawer();
                } catch(Exception e) { Toast.makeText(this,"Delete failed: "+e.getMessage(),Toast.LENGTH_LONG).show(); }
            }).show();
    }

    private void chooseImportTarget(File directory) {
        importTarget=directory;
        Intent intent=new Intent(Intent.ACTION_OPEN_DOCUMENT);
        intent.addCategory(Intent.CATEGORY_OPENABLE); intent.setType("*/*");
        startActivityForResult(intent,7101);
    }

    private void exportFile(File target) {
        try {
            importTarget = target.isDirectory() ? zipForTransfer(target) : target;
            Intent intent=new Intent(Intent.ACTION_CREATE_DOCUMENT);
            intent.addCategory(Intent.CATEGORY_OPENABLE); intent.setType("*/*");
            intent.putExtra(Intent.EXTRA_TITLE,importTarget.getName());
            startActivityForResult(intent,7102);
        } catch(Exception e) {
            Toast.makeText(this,"Export preparation failed: "+e.getMessage(),Toast.LENGTH_LONG).show();
        }
    }

    private void shareFile(File target) {
        try {
            File shared = target.isDirectory() ? zipForTransfer(target) : target;
            android.net.Uri uri=androidx.core.content.FileProvider.getUriForFile(this,getPackageName()+".fileprovider",shared);
            Intent send=new Intent(Intent.ACTION_SEND); send.setType("*/*");
            send.putExtra(Intent.EXTRA_STREAM,uri); send.addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION);
            startActivity(Intent.createChooser(send,"Share file or folder"));
        } catch(Exception e) { Toast.makeText(this,"Share failed: "+e.getMessage(),Toast.LENGTH_LONG).show(); }
    }

    private File zipForTransfer(File directory) throws IOException {
        File zip = new File(getCacheDir(), directory.getName() + "_" + System.currentTimeMillis() + ".zip");
        ZipOutputStream out = new ZipOutputStream(new FileOutputStream(zip));
        try { addToZip(directory, directory.getName(), out); }
        finally { out.close(); }
        return zip;
    }

    private void addToZip(File file, String entryName, ZipOutputStream out) throws IOException {
        if (file.isDirectory()) {
            File[] children = file.listFiles();
            if (children == null || children.length == 0) {
                out.putNextEntry(new ZipEntry(entryName + "/")); out.closeEntry();
            } else for (File child : children) addToZip(child, entryName + "/" + child.getName(), out);
        } else {
            out.putNextEntry(new ZipEntry(entryName));
            FileInputStream in = new FileInputStream(file);
            try { byte[] buffer = new byte[8192]; int count; while ((count = in.read(buffer)) > 0) out.write(buffer, 0, count); }
            finally { in.close(); }
            out.closeEntry();
        }
    }

    @Override protected void onActivityResult(int requestCode,int resultCode,Intent data) {
        super.onActivityResult(requestCode,resultCode,data);
        if(resultCode!=RESULT_OK || data==null || data.getData()==null) return;
        try {
            if(requestCode==7101 && importTarget!=null) {
                String name="imported_file";
                android.database.Cursor c=getContentResolver().query(data.getData(),null,null,null,null);
                if(c!=null) { try { int i=c.getColumnIndex(android.provider.OpenableColumns.DISPLAY_NAME); if(i>=0&&c.moveToFirst()) name=c.getString(i); } finally { c.close(); } }
                File dest=new File(importTarget,name); int n=2;
                while(dest.exists()) dest=new File(importTarget,n+++"_"+name);
                java.io.InputStream in=getContentResolver().openInputStream(data.getData());
                java.io.OutputStream out=new java.io.FileOutputStream(dest);
                try { byte[] b=new byte[8192]; int count; while((count=in.read(b))>0) out.write(b,0,count); }
                finally { in.close(); out.close(); }
                showDrawer(); Toast.makeText(this,"Imported "+dest.getName(),Toast.LENGTH_SHORT).show();
            } else if(requestCode==7102 && importTarget!=null) {
                java.io.InputStream in=new java.io.FileInputStream(importTarget);
                java.io.OutputStream out=getContentResolver().openOutputStream(data.getData());
                try { byte[] b=new byte[8192]; int count; while((count=in.read(b))>0) out.write(b,0,count); }
                finally { in.close(); if(out!=null) out.close(); }
                Toast.makeText(this,"Exported "+importTarget.getName(),Toast.LENGTH_SHORT).show();
            }
        } catch(Exception e) { Toast.makeText(this,"File operation failed: "+e.getMessage(),Toast.LENGTH_LONG).show(); }
    }

    private void showNewComponentDialog(File directory) {
        final String[] types={"folder","class","interface","enum","generic class","activity","xml","kotlin","txt","json"};
        new android.app.AlertDialog.Builder(this).setTitle("New component")
            .setItems(types,(d,which)->{
                if ("folder".equals(types[which])) promptFolderName(directory);
                else promptComponent(directory,types[which]);
            }).setNegativeButton("Cancel",null).show();
    }

    private void promptFolderName(File directory) {
        EditText name = new EditText(this);
        name.setSingleLine(true);
        name.setHint("Folder name");
        new android.app.AlertDialog.Builder(this).setTitle("New folder").setView(name)
            .setNegativeButton("Cancel", null)
            .setPositiveButton("Create", (dialog, which) -> {
                String value = name.getText().toString().trim();
                if (value.isEmpty() || value.contains("/") || value.contains("\\") ||
                    value.equals(".") || value.equals("..")) {
                    Toast.makeText(this, "Enter a valid folder name.", Toast.LENGTH_LONG).show();
                    return;
                }
                File folder = new File(directory, value);
                if (folder.exists()) {
                    Toast.makeText(this, "A file or folder with this name already exists.", Toast.LENGTH_LONG).show();
                    return;
                }
                if (folder.mkdirs()) {
                    Toast.makeText(this, "Folder created.", Toast.LENGTH_SHORT).show();
                    showDrawer();
                } else Toast.makeText(this, "Could not create folder.", Toast.LENGTH_LONG).show();
            }).show();
    }

    private void promptComponent(File directory,String type) {
        LinearLayout form=new LinearLayout(this); form.setOrientation(LinearLayout.VERTICAL); form.setPadding(dp(18),dp(8),dp(18),dp(4));
        EditText name=new EditText(this); name.setSingleLine(true); name.setHint(type.equals("xml")?"layout_name":"ComponentName"); form.addView(name);
        android.widget.Spinner access=new android.widget.Spinner(this);
        String[] accessValues={"public","package-private"};
        access.setAdapter(new ArrayAdapter<String>(this,android.R.layout.simple_spinner_dropdown_item,accessValues));
        if(type.equals("xml")||type.equals("txt")||type.equals("json")||type.equals("kotlin")) access.setVisibility(View.GONE);
        form.addView(access);
        android.widget.CheckBox main=new android.widget.CheckBox(this); main.setText("Create with main() method"); main.setTextColor(Color.WHITE);
        main.setVisibility(type.equals("class")||type.equals("generic class")?View.VISIBLE:View.GONE); form.addView(main);
        android.widget.CheckBox onCreate=new android.widget.CheckBox(this); onCreate.setText("Activity includes onCreate()"); onCreate.setTextColor(Color.WHITE);
        onCreate.setChecked(true); onCreate.setVisibility(type.equals("activity")?View.VISIBLE:View.GONE); form.addView(onCreate);
        new android.app.AlertDialog.Builder(this).setTitle("Create "+type).setView(form)
            .setNegativeButton("Cancel",null).setPositiveButton("Create",(d,w)->createComponent(directory,type,name.getText().toString().trim(),accessValues[access.getSelectedItemPosition()],main.isChecked(),onCreate.isChecked())).show();
    }

    private void createComponent(File directory,String type,String name,String access,boolean withMain,boolean withOnCreate) {
        boolean sourceType=type.equals("class")||type.equals("interface")||type.equals("enum")||type.equals("generic class")||type.equals("activity")||type.equals("kotlin");
        if(name.isEmpty() || (sourceType && !name.matches("[A-Za-z_][A-Za-z0-9_]*")) || (!sourceType && !name.matches("[A-Za-z0-9_.-]+"))) {
            Toast.makeText(this,"Enter a valid component name.",Toast.LENGTH_LONG).show(); return;
        }
        File base=directory;
        String ext;
        boolean kotlin=type.equals("kotlin");
        String pkg=readPackageFromProject();
        if(type.equals("xml")) base=findProjectFolder("res/layout");
        else if(type.equals("txt") || type.equals("json")) { /* keep selected directory */ }
        else {
            File sourceRoot = kotlin ? findProjectFolder("src/main/kotlin") : null;
            if(sourceRoot==null) sourceRoot=findProjectFolder("src/main/java");
            if(sourceRoot==null) sourceRoot=directory;
            base=new File(sourceRoot,pkg.replace(".",File.separator));
        }
        if(base==null) base=directory;
        if(!base.exists() && !base.mkdirs()) {
            Toast.makeText(this,"Cannot create destination folder.",Toast.LENGTH_LONG).show(); return;
        }
        File dest=new File(base,name+(type.equals("xml")?".xml":type.equals("txt")?".txt":type.equals("json")?".json":kotlin?".kt":".java"));
        if(dest.exists()) { Toast.makeText(this,"Component already exists.",Toast.LENGTH_SHORT).show(); return; }
        String modifier="package-private".equals(access)?"":access+" ";
        String source="";
        if(type.equals("xml")) source="<?xml version=\"1.0\" encoding=\"utf-8\"?>\n<LinearLayout xmlns:android=\"http://schemas.android.com/apk/res/android\" android:layout_width=\"match_parent\" android:layout_height=\"match_parent\" android:orientation=\"vertical\">\n</LinearLayout>\n";
        else if(type.equals("txt")) source="";
        else if(type.equals("json")) source="{\n  \"name\": \""+name+"\"\n}\n";
        else if(kotlin) source="package "+pkg+"\n\nclass "+name+" {\n}\n";
        else if(type.equals("interface")) source="package "+pkg+";\n\n"+modifier+"interface "+name+" {\n}\n";
        else if(type.equals("enum")) source="package "+pkg+";\n\n"+modifier+"enum "+name+" {\n    ;\n}\n";
        else if(type.equals("activity")) source="package "+pkg+";\n\n"+modifier+"class "+name+" extends android.app.Activity {\n"+(withOnCreate?"    @Override\n    protected void onCreate(android.os.Bundle savedInstanceState) {\n        super.onCreate(savedInstanceState);\n    }\n":"")+"}\n";
        else source="package "+pkg+";\n\n"+modifier+"class "+name+(type.equals("generic class")?"<T>":"")+" {\n"+(withMain?"    public static void main(String[] args) {\n    }\n":"")+"}\n";
        try { FileOutputStream out=new FileOutputStream(dest); try{out.write(source.getBytes(StandardCharsets.UTF_8));}finally{out.close();}
            openInTab(dest); showDrawer(); Toast.makeText(this,"Created "+dest.getName(),Toast.LENGTH_SHORT).show();
        } catch(Exception e){Toast.makeText(this,"Create failed: "+e.getMessage(),Toast.LENGTH_LONG).show();}
    }

    private File findProjectFolder(String suffix) {
        File[] found=new File[1]; findFolder(projectRoot,suffix,found); return found[0];
    }
    private void findFolder(File dir,String suffix,File[] found) {
        if(found[0]!=null)return;
        if(dir.getPath().replace(File.separatorChar,'/').endsWith(suffix)){found[0]=dir;return;}
        File[] children=dir.listFiles(); if(children!=null)for(File f:children)if(f.isDirectory())findFolder(f,suffix,found);
    }
    private String readPackageFromProject() {
        File marker=new File(projectRoot,".ideplus-project");
        try { java.io.BufferedReader r=new java.io.BufferedReader(new java.io.FileReader(marker)); try {String line;while((line=r.readLine())!=null)if(line.startsWith("package="))return line.substring(8).trim();}finally{r.close();} } catch(Exception ignored){}
        return "com.example.app";
    }

    private void updateCompletionContext(Editable editable) {
        if (codeEditor == null || activeFile() == null) return;
        int cursor = codeEditor.getSelectionStart();
        if (cursor < 0 || cursor > editable.length()) cursor = editable.length();

        int tokenStart = cursor;
        while (tokenStart > 0) {
            char ch = editable.charAt(tokenStart - 1);
            if (Character.isLetterOrDigit(ch) || ch == '_' || ch == '$' || ch == ':') tokenStart--;
            else break;
        }
        String prefix = editable.subSequence(tokenStart, cursor).toString();
        char beforeToken = tokenStart > 0 ? editable.charAt(tokenStart - 1) : '\0';
        String ext = extension(activeFile());
        String mode;

        if ("xml".equals(ext)) {
            String beforeCursor = editable.subSequence(0, cursor).toString();
            int openTag = beforeCursor.lastIndexOf('<');
            int closeTag = beforeCursor.lastIndexOf('>');
            if (openTag > closeTag) {
                mode = beforeToken == '<' ? "xml-tag" : "xml-attr";
            } else {
                mode = "xml";
            }
        } else if (beforeToken == '.') {
            mode = "member";
        } else if (beforeToken == '@') {
            mode = "annotation";
        } else if ("kt".equals(ext) || "kts".equals(ext)) {
            mode = "kotlin";
        } else {
            mode = "java";
        }

        if (!mode.equals(activeCompletionMode)) {
            activeCompletionMode = mode;
            completionAdapter = new ArrayAdapter<String>(this,
                android.R.layout.simple_dropdown_item_1line, completionWords(mode));
            codeEditor.setAdapter(completionAdapter);
        }
        if (prefix.length() >= 1 && completionAdapter != null) {
            completionAdapter.getFilter().filter(prefix, count -> {
                if (count > 0 && codeEditor != null && codeEditor.hasFocus()) codeEditor.showDropDown();
                else if (codeEditor != null) codeEditor.dismissDropDown();
            });
        } else if (codeEditor != null) {
            codeEditor.dismissDropDown();
        }
    }

    private String[] completionWords(String mode) {
        if ("xml-tag".equals(mode)) return new String[] {
            "LinearLayout", "RelativeLayout", "FrameLayout", "ConstraintLayout",
            "TextView", "EditText", "Button", "ImageView", "ImageButton",
            "ScrollView", "HorizontalScrollView", "RecyclerView", "ProgressBar",
            "Switch", "CheckBox", "RadioButton", "androidx.cardview.widget.CardView"
        };
        if ("xml-attr".equals(mode)) return new String[] {
            "android:layout_width", "android:layout_height", "android:id",
            "android:orientation", "android:gravity", "android:layout_gravity",
            "android:text", "android:textSize", "android:textColor",
            "android:background", "android:padding", "android:paddingStart",
            "android:paddingEnd", "android:margin", "android:layout_margin",
            "android:hint", "android:src", "android:contentDescription",
            "android:visibility", "android:clickable", "android:focusable",
            "match_parent", "wrap_content"
        };
        if ("xml".equals(mode)) return new String[] {
            "LinearLayout", "ConstraintLayout", "FrameLayout", "TextView", "EditText",
            "Button", "ImageView", "ScrollView", "android:layout_width",
            "android:layout_height", "android:id", "android:orientation",
            "match_parent", "wrap_content"
        };
        if ("member".equals(mode)) return new String[] {
            "setText(", "getText()", "setTextColor(", "setTextSize(",
            "setOnClickListener(", "setVisibility(", "setEnabled(",
            "setBackground(", "setBackgroundColor(", "setPadding(",
            "findViewById(", "getContext()", "getResources()",
            "length()", "isEmpty()", "equals(", "toString()",
            "add(", "remove(", "clear()", "size()", "get("
        };
        if ("annotation".equals(mode)) return new String[] {
            "Override", "Deprecated", "SuppressWarnings", "Nullable", "NonNull",
            "Keep", "RequiresApi", "TargetApi"
        };
        if ("kotlin".equals(mode)) return new String[] {
            "fun", "val", "var", "class", "object", "interface", "enum",
            "data", "sealed", "abstract", "override", "private", "public",
            "protected", "internal", "return", "if", "else", "when", "for",
            "while", "in", "is", "as", "this", "super", "null", "true", "false",
            "suspend", "lateinit", "companion", "init", "by", "try", "catch",
            "Activity", "Bundle", "onCreate", "setContentView", "findViewById"
        };
        return new String[] {
            "public", "private", "protected", "class", "interface", "enum",
            "void", "int", "long", "float", "double", "boolean", "String",
            "char", "byte", "short", "return", "if", "else", "for", "while",
            "switch", "case", "try", "catch", "finally", "throw", "throws",
            "new", "this", "super", "static", "final", "abstract", "package",
            "import", "extends", "implements", "Activity", "AppCompatActivity",
            "Bundle", "View", "TextView", "EditText", "Button", "LinearLayout",
            "OnClickListener", "onCreate", "setContentView", "findViewById",
            "setOnClickListener", "getApplicationContext", "Intent", "Toast",
            "ArrayList", "HashMap", "Runnable", "Override", "Deprecated"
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
            tab.setSingleLine(true);
            tab.setEllipsize(android.text.TextUtils.TruncateAt.END);
            tab.setPadding(dp(8), dp(6), dp(8), dp(6));
            tab.setBackgroundColor(selected ? Color.rgb(37, 58, 91) : Color.rgb(18, 28, 45));
            LinearLayout.LayoutParams p = new LinearLayout.LayoutParams(dp(116), -2);
            p.setMargins(dp(2), dp(2), dp(2), dp(2));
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
        suppressHistory = true;
        codeEditor.setText(text);
        suppressHistory = false;
        undoHistory.clear();
        redoHistory.clear();
        updateUndoRedoButtons();
        filenameLabel.setText(file.getName());
        updateLineNumbers(codeEditor.getText());
        codeEditor.setSelection(codeEditor.length());
        highlight(codeEditor.getText());
    }

    private void updateLineNumbers(CharSequence source) {
        if (lineNumbers == null) return;
        int count = 1;
        for (int i = 0; i < source.length(); i++) if (source.charAt(i) == '\n') count++;
        StringBuilder numbers = new StringBuilder();
        for (int i = 1; i <= count; i++) {
            numbers.append(i);
            if (i < count) numbers.append('\n');
        }
        lineNumbers.setText(numbers.toString());
    }

    private void addSymbolBar(LinearLayout page) {
        android.widget.HorizontalScrollView scroll = new android.widget.HorizontalScrollView(this);
        scroll.setHorizontalScrollBarEnabled(false);
        scroll.setLayoutDirection(View.LAYOUT_DIRECTION_LTR);
        scroll.setTextDirection(View.TEXT_DIRECTION_LTR);
        LinearLayout keys = new LinearLayout(this);
        keys.setOrientation(LinearLayout.HORIZONTAL);
        keys.setLayoutDirection(View.LAYOUT_DIRECTION_LTR);
        keys.setTextDirection(View.TEXT_DIRECTION_LTR);
        keys.setGravity(Gravity.CENTER_VERTICAL);
        keys.setPadding(dp(2), dp(3), dp(2), dp(3));
        TextView tabKey = label("→", 19, Color.WHITE, true);
        tabKey.setGravity(Gravity.CENTER);
        tabKey.setLayoutDirection(View.LAYOUT_DIRECTION_LTR);
        tabKey.setTextDirection(View.TEXT_DIRECTION_LTR);
        tabKey.setPadding(dp(12), dp(8), dp(12), dp(8));
        tabKey.setMinWidth(dp(44));
        tabKey.setBackgroundColor(Color.rgb(37, 99, 235));
        LinearLayout.LayoutParams tabKeyParams = new LinearLayout.LayoutParams(-2, dp(42));
        tabKeyParams.setMargins(dp(2), 0, dp(4), 0);
        keys.addView(tabKey, tabKeyParams);
        tabKey.setOnClickListener(v -> insertEditorText("    "));

        // Ordered from most frequently used beside TAB to less frequently used at the far end.
        String[] symbols = {"(", ")", "{", "}", "[", "]", ";", ".", "=", "\"", "'", ":",
            ",", "+", "-", "*", "/", "%", "&&", "||", "!", "?", "@", "#", "$",
            "<", ">", "_", "->", "=>", "\\", "|", "&", "^", "~", "==" , "!="};
        for (String symbol : symbols) {
            TextView key = label(symbol, 14, Color.WHITE, true);
            key.setGravity(Gravity.CENTER);
            key.setLayoutDirection(View.LAYOUT_DIRECTION_LTR);
            key.setTextDirection(View.TEXT_DIRECTION_LTR);
            key.setPadding(dp(9), dp(8), dp(9), dp(8));
            key.setMinWidth(dp(38));
            key.setBackgroundColor(Color.rgb(30, 41, 59));
            LinearLayout.LayoutParams kp = new LinearLayout.LayoutParams(-2, dp(42));
            kp.setMargins(dp(2), 0, dp(2), 0);
            keys.addView(key, kp);
            key.setOnClickListener(v -> {
                if ("\"".equals(symbol) || "'".equals(symbol)) {
                    insertEditorPair(symbol);
                } else if ("(".equals(symbol) || ")".equals(symbol) ||
                    "{".equals(symbol) || "}".equals(symbol) ||
                    "[".equals(symbol) || "]".equals(symbol) ||
                    "<".equals(symbol) || ">".equals(symbol)) {
                    insertBracketPair(symbol);
                } else {
                    insertEditorText(symbol);
                }
            });
        }
        scroll.addView(keys);
        LinearLayout.LayoutParams sp = new LinearLayout.LayoutParams(-1, dp(48));
        sp.topMargin = dp(4);
        page.addView(scroll, sp);
    }

    private void insertEditorText(String value) {
        if (codeEditor == null) return;
        codeEditor.requestFocus();
        Editable editable = codeEditor.getText();
        int start = Math.max(0, codeEditor.getSelectionStart());
        int end = Math.max(start, codeEditor.getSelectionEnd());
        editable.replace(start, end, value);
        codeEditor.setSelection(start + value.length());
    }

    private void insertEditorPair(String quote) {
        if (codeEditor == null) return;
        codeEditor.requestFocus();
        Editable editable = codeEditor.getText();
        int start = Math.max(0, codeEditor.getSelectionStart());
        int end = Math.max(start, codeEditor.getSelectionEnd());
        editable.replace(start, end, quote + quote);
        codeEditor.setSelection(start + quote.length());
    }

    private void insertBracketPair(String selectedBracket) {
        String pair;
        if ("(".equals(selectedBracket) || ")".equals(selectedBracket)) pair = "()";
        else if ("{".equals(selectedBracket) || "}".equals(selectedBracket)) pair = "{}";
        else if ("[".equals(selectedBracket) || "]".equals(selectedBracket)) pair = "[]";
        else pair = "<>";
        if (codeEditor == null) return;
        codeEditor.requestFocus();
        Editable editable = codeEditor.getText();
        int start = Math.max(0, codeEditor.getSelectionStart());
        int end = Math.max(start, codeEditor.getSelectionEnd());
        editable.replace(start, end, pair);
        codeEditor.setSelection(start + 1);
    }

    private void updateUndoRedoButtons() {
        if (undoButton != null) {
            boolean canUndo = !undoHistory.isEmpty();
            undoButton.setEnabled(canUndo);
            undoButton.setTextColor(canUndo ? Color.WHITE : Color.rgb(71, 85, 105));
            undoButton.setAlpha(canUndo ? 1f : 0.55f);
        }
        if (redoButton != null) {
            boolean canRedo = !redoHistory.isEmpty();
            redoButton.setEnabled(canRedo);
            redoButton.setTextColor(canRedo ? Color.WHITE : Color.rgb(71, 85, 105));
            redoButton.setAlpha(canRedo ? 1f : 0.55f);
        }
    }

    private void undoEdit() {
        if (undoHistory.isEmpty()) {
            Toast.makeText(this, "Nothing to undo", Toast.LENGTH_SHORT).show();
            return;
        }
        redoHistory.push(codeEditor.getText().toString());
        restoreEditorText(undoHistory.pop());
        updateUndoRedoButtons();
    }

    private void redoEdit() {
        if (redoHistory.isEmpty()) {
            Toast.makeText(this, "Nothing to redo", Toast.LENGTH_SHORT).show();
            return;
        }
        undoHistory.push(codeEditor.getText().toString());
        restoreEditorText(redoHistory.pop());
        updateUndoRedoButtons();
    }

    private void restoreEditorText(String value) {
        int cursor = Math.max(0, codeEditor.getSelectionStart());
        suppressHistory = true;
        codeEditor.setText(value);
        codeEditor.setSelection(Math.min(cursor, codeEditor.length()));
        suppressHistory = false;
        saveCurrentBuffer();
        highlight(codeEditor.getText());
        updateLineNumbers(codeEditor.getText());
        updateUndoRedoButtons();
    }

    private void saveCurrentBuffer() {
        File file = activeFile();
        if (file != null && codeEditor != null) {
            buffers.put(file.getAbsolutePath(), codeEditor.getText().toString());
        }
    }

    private void installSyntaxHighlighting() {
        codeEditor.addTextChangedListener(new TextWatcher() {
            @Override public void beforeTextChanged(CharSequence s, int start, int count, int after) {
                pendingHistoryText = s.toString();
            }
            @Override public void onTextChanged(CharSequence s, int start, int before, int count) { }
            @Override public void afterTextChanged(Editable editable) {
                if (!suppressHistory && pendingHistoryText != null &&
                    !pendingHistoryText.equals(editable.toString())) {
                    undoHistory.push(pendingHistoryText);
                    while (undoHistory.size() > 100) undoHistory.removeLast();
                    redoHistory.clear();
                }
                pendingHistoryText = null;
                updateUndoRedoButtons();
                saveCurrentBuffer();
                updateLineNumbers(editable);
                if (!highlighting) highlight(editable);
                updateCompletionContext(editable);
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
        // Re-assert LTR every time the scrolling mode changes. START follows the
        // device locale and can incorrectly resolve to RIGHT on Arabic devices.
        codeEditor.setTextDirection(View.TEXT_DIRECTION_LTR);
        codeEditor.setLayoutDirection(View.LAYOUT_DIRECTION_LTR);
        codeEditor.setGravity(Gravity.TOP | Gravity.LEFT);
        wordWrap = !wordWrap;
        codeEditor.setHorizontallyScrolling(!wordWrap);
        codeEditor.setHorizontalScrollBarEnabled(!wordWrap);
        codeEditor.setOverScrollMode(View.OVER_SCROLL_IF_CONTENT_SCROLLS);
        codeEditor.requestLayout();
        codeEditor.invalidate();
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
 ||
                     selected.charAt(selected.length() - 1) == ':');
                if (wordEnding && (afterWord >= editable.length() ||
                    !Character.isWhitespace(editable.charAt(afterWord)))) {
                    editable.insert(afterWord, " ");
                    afterWord++;
                }
                setSelection(afterWord);
                dismissDropDown();
            }
            @Override protected void onScrollChanged(int l, int t, int oldl, int oldt) {
                super.onScrollChanged(l, t, oldl, oldt);
                if (lineNumbers != null) lineNumbers.scrollTo(0, t);
            }
        };
        // Source code must always use left-to-right direction, regardless of device language.
        codeEditor.setTextDirection(View.TEXT_DIRECTION_LTR);
        codeEditor.setLayoutDirection(View.LAYOUT_DIRECTION_LTR);
        codeEditor.setTextAlignment(View.TEXT_ALIGNMENT_GRAVITY);
        codeEditor.setGravity(Gravity.TOP | Gravity.LEFT);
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
        completionAdapter = new ArrayAdapter<String>(this,
            android.R.layout.simple_dropdown_item_1line, completionWords("java"));
        codeEditor.setAdapter(completionAdapter);
        codeEditor.setHorizontallyScrolling(false);
        codeEditor.setHorizontalScrollBarEnabled(true);
        codeEditor.setDropDownHeight(dp(180));
        codeEditor.setOnItemClickListener((parent, view, position, id) -> {
            saveCurrentBuffer();
            highlight(codeEditor.getText());
        });
        codeEditor.setOnKeyListener((v, keyCode, event) -> {
            if (keyCode == android.view.KeyEvent.KEYCODE_ENTER &&
                event.getAction() == android.view.KeyEvent.ACTION_DOWN) {
                codeEditor.dismissDropDown();
                Editable editable = codeEditor.getText();
                int cursor = Math.max(0, codeEditor.getSelectionStart());
                int lineStart = cursor;
                while (lineStart > 0 && editable.charAt(lineStart - 1) != '\n') lineStart--;
                int indentEnd = lineStart;
                while (indentEnd < editable.length()) {
                    char ch = editable.charAt(indentEnd);
                    if (ch == ' ' || ch == '\t') indentEnd++;
                    else break;
                }
                String indent = editable.subSequence(lineStart, indentEnd).toString();
                boolean betweenBraces = cursor > 0 && cursor < editable.length() &&
                    editable.charAt(cursor - 1) == '{' && editable.charAt(cursor) == '}';
                String insertion;
                int newCursor;
                if (betweenBraces) {
                    insertion = "\n" + indent + "    " + "\n" + indent;
                    newCursor = cursor + 1 + indent.length() + 4;
                } else {
                    insertion = "\n" + indent;
                    newCursor = cursor + insertion.length();
                }
                editable.insert(cursor, insertion);
                codeEditor.setSelection(newCursor);
                saveCurrentBuffer();
                return true;
            }
            return false;
        });
        editorRow.addView(codeEditor, new LinearLayout.LayoutParams(0, -1, 1));
        page.addView(editorRow, new LinearLayout.LayoutParams(-1, 0, 1));
        addSymbolBar(page);
        rootFrame.addView(page, new android.widget.FrameLayout.LayoutParams(-1, -1));

        drawerScrim = new View(this);
        drawerScrim.setBackgroundColor(0x99000000);
        drawerScrim.setVisibility(View.GONE);
        rootFrame.addView(drawerScrim, new android.widget.FrameLayout.LayoutParams(-1, -1));
        drawerScrim.setOnClickListener(v -> hideDrawer());

        android.widget.ScrollView drawerScroll = new android.widget.ScrollView(this);
        drawerScroll.setFillViewport(true);
        drawerContent = new LinearLayout(this);
        drawerContent.setOrientation(LinearLayout.VERTICAL);
        drawerContent.setPadding(dp(14), dp(18), dp(10), dp(20));
        drawerContent.setBackgroundColor(Color.rgb(17, 27, 45));
        drawerScroll.addView(drawerContent);
        android.widget.FrameLayout.LayoutParams drawerParams =
            new android.widget.FrameLayout.LayoutParams(dp(300), -1, Gravity.LEFT);
        drawerScroll.setVisibility(View.GONE);
        rootFrame.addView(drawerScroll, drawerParams);
        drawerScroll.setTag("IDEPLUS_DRAWER");
        drawerContent.setTag(drawerScroll);
        setContentView(rootFrame);
    }

    private void showDrawer() {
        android.view.View drawer = (android.view.View) drawerContent.getTag();
        drawerContent.removeAllViews();
        TextView heading = label("PROJECT FILES", 16, Color.WHITE, true);
        heading.setPadding(dp(8), dp(4), dp(8), dp(14));
        drawerContent.addView(heading);
        TextView root = label("⌂  " + projectRoot.getName(), 14, Color.rgb(96,165,250), true);
        root.setPadding(dp(8), dp(10), dp(8), dp(10));
        drawerContent.addView(root);
        root.setOnClickListener(v -> { hideDrawer(); });
        addTreeEntries(projectRoot, drawerContent, 0);
        boolean opening = drawer.getVisibility() != View.VISIBLE;
        drawer.animate().cancel();
        drawerScrim.animate().cancel();
        drawer.setVisibility(View.VISIBLE);
        drawer.bringToFront();
        drawerScrim.setVisibility(View.VISIBLE);
        if (opening) {
            drawer.setTranslationX(-dp(300));
            drawerScrim.setAlpha(0f);
            drawer.animate().translationX(0f).setDuration(460)
                .setInterpolator(new android.view.animation.DecelerateInterpolator(1.5f))
                .start();
            drawerScrim.animate().alpha(1f).setDuration(380).start();
        } else {
            drawer.setTranslationX(0f);
            drawerScrim.setAlpha(1f);
        }
    }

    private void hideDrawer() {
        android.view.View drawer = (android.view.View) drawerContent.getTag();
        if (drawer.getVisibility() != View.VISIBLE) return;
        drawer.animate().cancel();
        drawerScrim.animate().cancel();
        drawer.animate().translationX(-dp(300)).setDuration(420)
            .setInterpolator(new android.view.animation.AccelerateInterpolator(1.2f))
            .withEndAction(() -> {
                drawer.setVisibility(View.GONE);
                drawer.setTranslationX(0f);
            }).start();
        drawerScrim.animate().alpha(0f).setDuration(320)
            .withEndAction(() -> {
                drawerScrim.setVisibility(View.GONE);
                drawerScrim.setAlpha(1f);
            }).start();
    }

    private void addTreeEntries(File directory, LinearLayout parent, int depth) {
        File[] children = directory.listFiles();
        if (children == null) return;
        java.util.Arrays.sort(children, (a,b) -> {
            if (a.isDirectory() != b.isDirectory()) return a.isDirectory() ? -1 : 1;
            return a.getName().compareToIgnoreCase(b.getName());
        });
        for (File child : children) {
            if (child.getName().equals(".ideplus-project") || child.getName().equals(".git")) continue;
            LinearLayout row = new LinearLayout(this);
            row.setGravity(Gravity.CENTER_VERTICAL);
            row.setPadding(dp(5 + depth * 12), dp(8), dp(5), dp(8));
            row.setBackgroundColor(Color.TRANSPARENT);
            String icon = child.isDirectory() ? "📁" : fileIcon(child);
            TextView name = label(icon + "  " + child.getName(), 13,
                child.isDirectory() ? Color.rgb(191,219,254) : Color.rgb(226,232,240), false);
            row.addView(name, new LinearLayout.LayoutParams(-1, -2));
            parent.addView(row);
            row.setOnClickListener(v -> {
                if (child.isDirectory()) {
                    Object tag = row.getTag();
                    if (tag instanceof LinearLayout) {
                        parent.removeView((LinearLayout) tag);
                        row.setTag(null);
                        expandedDirectories.remove(child.getAbsolutePath());
                    } else {
                        int index = parent.indexOfChild(row);
                        LinearLayout nested = new LinearLayout(this);
                        nested.setOrientation(LinearLayout.VERTICAL);
                        parent.addView(nested, index + 1);
                        row.setTag(nested);
                        expandedDirectories.add(child.getAbsolutePath());
                        addTreeEntries(child, nested, depth + 1);
                    }
                } else {
                    hideDrawer();
                    openInTab(child);
                }
            });
            if (child.isDirectory() && expandedDirectories.contains(child.getAbsolutePath())) {
                LinearLayout nested = new LinearLayout(this);
                nested.setOrientation(LinearLayout.VERTICAL);
                int index = parent.indexOfChild(row);
                parent.addView(nested, index + 1);
                row.setTag(nested);
                addTreeEntries(child, nested, depth + 1);
            }
            row.setOnLongClickListener(v -> {
                if (pendingTransfer != null) {
                    startFileDrag(row);
                } else showFileActions(child);
                return true;
            });
            row.setOnDragListener((v,event) -> {
                if (child.isDirectory() && event.getAction() == android.view.DragEvent.ACTION_DRAG_STARTED)
                    return true;
                if (child.isDirectory() && event.getAction() == android.view.DragEvent.ACTION_DRAG_ENTERED) {
                    row.setBackgroundColor(Color.rgb(37, 99, 235)); return true;
                }
                if (child.isDirectory() && event.getAction() == android.view.DragEvent.ACTION_DRAG_EXITED) {
                    row.setBackgroundColor(Color.TRANSPARENT); return true;
                }
                if (child.isDirectory() && event.getAction() == android.view.DragEvent.ACTION_DROP) {
                    row.setBackgroundColor(Color.TRANSPARENT);
                    completeTransfer(child);
                    return true;
                }
                return true;
            });
        }
    }

    private String fileIcon(File file) {
        String ext = extension(file);
        if ("java".equals(ext)) return "☕";
        if ("kt".equals(ext) || "kts".equals(ext)) return "🟣";
        if ("xml".equals(ext)) return "◇";
        if ("json".equals(ext)) return "{}";
        if ("txt".equals(ext) || "md".equals(ext)) return "▤";
        if ("gradle".equals(ext)) return "🐘";
        return "📄";
    }

    private void showFileActions(File target) {
        String[] options = {"New", "Rename", "Duplicate", "Copy (drag)", "Move (drag)",
            "Import", "Export", "Share", "Delete", "Copy path"};
        new android.app.AlertDialog.Builder(this).setTitle(target.getName())
            .setItems(options, (dialog, which) -> {
                switch (which) {
                    case 0: showNewComponentDialog(target.isDirectory() ? target : target.getParentFile()); break;
                    case 1: renameFile(target); break;
                    case 2: duplicateFile(target); break;
                    case 3: pendingTransfer = target; pendingMove = false; showDrawer();
                        Toast.makeText(this, "Long-press this item, then drag it onto a folder.", Toast.LENGTH_LONG).show(); break;
                    case 4: pendingTransfer = target; pendingMove = true; showDrawer();
                        Toast.makeText(this, "Long-press this item, then drag it onto a folder.", Toast.LENGTH_LONG).show(); break;
                    case 5: chooseImportTarget(target.isDirectory() ? target : target.getParentFile()); break;
                    case 6: exportFile(target); break;
                    case 7: shareFile(target); break;
                    case 8: deleteFile(target); break;
                    case 9: android.content.ClipboardManager cm = (android.content.ClipboardManager)getSystemService(CLIPBOARD_SERVICE);
                        cm.setPrimaryClip(android.content.ClipData.newPlainText("File path", target.getAbsolutePath()));
                        Toast.makeText(this, "Path copied", Toast.LENGTH_SHORT).show(); break;
                }
            }).show();
    }

    private void startFileDrag(View row) {
        if (pendingTransfer == null) return;
        android.content.ClipData data = android.content.ClipData.newPlainText("IDE PLUS file", pendingTransfer.getAbsolutePath());
        android.view.View.DragShadowBuilder shadow = new android.view.View.DragShadowBuilder(row);
        if (android.os.Build.VERSION.SDK_INT >= 24)
            row.startDragAndDrop(data, shadow, null, 0);
        else row.startDrag(data, shadow, null, 0);
    }

    private void completeTransfer(File destination) {
        if (pendingTransfer == null) return;
        try {
            File source = pendingTransfer.getCanonicalFile();
            File dest = new File(destination, source.getName()).getCanonicalFile();
            ensureInsideProject(dest);
            if (dest.equals(source) || dest.getPath().startsWith(source.getPath() + File.separator))
                throw new IOException("Cannot place a folder inside itself.");
            if (dest.exists()) throw new IOException("A file with this name already exists.");
            if (pendingMove) {
                if (!source.renameTo(dest)) {
                    copyRecursively(source, dest);
                    deleteRecursively(source);
                }
            } else copyRecursively(source, dest);
            pendingTransfer = null;
            Toast.makeText(this, pendingMove ? "Moved" : "Copied", Toast.LENGTH_SHORT).show();
            showDrawer();
        } catch (Exception e) {
            Toast.makeText(this, "Transfer failed: " + e.getMessage(), Toast.LENGTH_LONG).show();
        }
    }

    private void ensureInsideProject(File file) throws IOException {
        String prefix = projectRoot.getCanonicalPath() + File.separator;
        if (!file.getCanonicalPath().startsWith(prefix)) throw new IOException("Outside project.");
    }

    private void copyRecursively(File source, File destination) throws IOException {
        if (source.isDirectory()) {
            if (!destination.mkdirs() && !destination.isDirectory()) throw new IOException("Cannot create folder.");
            File[] children = source.listFiles();
            if (children != null) for (File child : children)
                copyRecursively(child, new File(destination, child.getName()));
        } else {
            java.io.InputStream in = new java.io.FileInputStream(source);
            java.io.OutputStream out = new java.io.FileOutputStream(destination);
            try { byte[] buffer = new byte[8192]; int n; while ((n=in.read(buffer))>0) out.write(buffer,0,n); }
            finally { in.close(); out.close(); }
        }
    }

    private void deleteRecursively(File file) throws IOException {
        if (file.isDirectory()) {
            File[] children = file.listFiles();
            if (children != null) for (File child : children) deleteRecursively(child);
        }
        if (!file.delete()) throw new IOException("Cannot delete " + file.getName());
    }

    private void renameFile(File target) {
        EditText input = new EditText(this); input.setSingleLine(true); input.setText(target.getName());
        new android.app.AlertDialog.Builder(this).setTitle("Rename")
            .setView(input).setNegativeButton("Cancel", null)
            .setPositiveButton("Rename", (d,w) -> {
                String name=input.getText().toString().trim();
                if (name.isEmpty() || name.contains("/") || name.contains("\\") || name.equals(".") || name.equals("..")) return;
                File dest=new File(target.getParentFile(),name);
                if (dest.exists()) { Toast.makeText(this,"Name already exists",Toast.LENGTH_SHORT).show(); return; }
                if (target.renameTo(dest)) {
                    int index=indexOf(target); if(index>=0) openFiles.set(index,dest);
                    String old=target.getAbsolutePath(); String value=buffers.remove(old);
                    if(value!=null) buffers.put(dest.getAbsolutePath(),value);
                    renderTabs(); showDrawer();
                } else Toast.makeText(this,"Rename failed",Toast.LENGTH_SHORT).show();
            }).show();
    }

    private void duplicateFile(File target) {
        File dest = new File(target.getParentFile(), target.getName() + " copy");
        int n=2; while(dest.exists()) dest=new File(target.getParentFile(),target.getName()+" copy "+(n++));
        try { copyRecursively(target,dest); showDrawer(); }
        catch(Exception e) { Toast.makeText(this,"Duplicate failed: "+e.getMessage(),Toast.LENGTH_LONG).show(); }
    }

    private void deleteFile(File target) {
        new android.app.AlertDialog.Builder(this).setTitle("Delete " + target.getName() + "?")
            .setMessage("This action cannot be undone.")
            .setNegativeButton("Cancel",null).setPositiveButton("Delete",(d,w)->{
                try {
                    deleteRecursively(target);
                    for(int i=openFiles.size()-1;i>=0;i--) if(openFiles.get(i).equals(target) ||
                        openFiles.get(i).getPath().startsWith(target.getPath()+File.separator)) openFiles.remove(i);
                    ArrayList<String> removeKeys = new ArrayList<>();
                    for (String key : buffers.keySet()) if (key.equals(target.getAbsolutePath()) ||
                        key.startsWith(target.getAbsolutePath()+File.separator)) removeKeys.add(key);
                    for (String key : removeKeys) buffers.remove(key);
                    if(activeIndex>=openFiles.size()) activeIndex=openFiles.size()-1;
                    renderTabs(); if(activeFile()!=null) loadActiveFile(); else { codeEditor.setText(""); filenameLabel.setText("No file"); }
                    showDrawer();
                } catch(Exception e) { Toast.makeText(this,"Delete failed: "+e.getMessage(),Toast.LENGTH_LONG).show(); }
            }).show();
    }

    private void chooseImportTarget(File directory) {
        importTarget=directory;
        Intent intent=new Intent(Intent.ACTION_OPEN_DOCUMENT);
        intent.addCategory(Intent.CATEGORY_OPENABLE); intent.setType("*/*");
        startActivityForResult(intent,7101);
    }

    private void exportFile(File target) {
        try {
            importTarget = target.isDirectory() ? zipForTransfer(target) : target;
            Intent intent=new Intent(Intent.ACTION_CREATE_DOCUMENT);
            intent.addCategory(Intent.CATEGORY_OPENABLE); intent.setType("*/*");
            intent.putExtra(Intent.EXTRA_TITLE,importTarget.getName());
            startActivityForResult(intent,7102);
        } catch(Exception e) {
            Toast.makeText(this,"Export preparation failed: "+e.getMessage(),Toast.LENGTH_LONG).show();
        }
    }

    private void shareFile(File target) {
        try {
            File shared = target.isDirectory() ? zipForTransfer(target) : target;
            android.net.Uri uri=androidx.core.content.FileProvider.getUriForFile(this,getPackageName()+".fileprovider",shared);
            Intent send=new Intent(Intent.ACTION_SEND); send.setType("*/*");
            send.putExtra(Intent.EXTRA_STREAM,uri); send.addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION);
            startActivity(Intent.createChooser(send,"Share file or folder"));
        } catch(Exception e) { Toast.makeText(this,"Share failed: "+e.getMessage(),Toast.LENGTH_LONG).show(); }
    }

    private File zipForTransfer(File directory) throws IOException {
        File zip = new File(getCacheDir(), directory.getName() + "_" + System.currentTimeMillis() + ".zip");
        ZipOutputStream out = new ZipOutputStream(new FileOutputStream(zip));
        try { addToZip(directory, directory.getName(), out); }
        finally { out.close(); }
        return zip;
    }

    private void addToZip(File file, String entryName, ZipOutputStream out) throws IOException {
        if (file.isDirectory()) {
            File[] children = file.listFiles();
            if (children == null || children.length == 0) {
                out.putNextEntry(new ZipEntry(entryName + "/")); out.closeEntry();
            } else for (File child : children) addToZip(child, entryName + "/" + child.getName(), out);
        } else {
            out.putNextEntry(new ZipEntry(entryName));
            FileInputStream in = new FileInputStream(file);
            try { byte[] buffer = new byte[8192]; int count; while ((count = in.read(buffer)) > 0) out.write(buffer, 0, count); }
            finally { in.close(); }
            out.closeEntry();
        }
    }

    @Override protected void onActivityResult(int requestCode,int resultCode,Intent data) {
        super.onActivityResult(requestCode,resultCode,data);
        if(resultCode!=RESULT_OK || data==null || data.getData()==null) return;
        try {
            if(requestCode==7101 && importTarget!=null) {
                String name="imported_file";
                android.database.Cursor c=getContentResolver().query(data.getData(),null,null,null,null);
                if(c!=null) { try { int i=c.getColumnIndex(android.provider.OpenableColumns.DISPLAY_NAME); if(i>=0&&c.moveToFirst()) name=c.getString(i); } finally { c.close(); } }
                File dest=new File(importTarget,name); int n=2;
                while(dest.exists()) dest=new File(importTarget,n+++"_"+name);
                java.io.InputStream in=getContentResolver().openInputStream(data.getData());
                java.io.OutputStream out=new java.io.FileOutputStream(dest);
                try { byte[] b=new byte[8192]; int count; while((count=in.read(b))>0) out.write(b,0,count); }
                finally { in.close(); out.close(); }
                showDrawer(); Toast.makeText(this,"Imported "+dest.getName(),Toast.LENGTH_SHORT).show();
            } else if(requestCode==7102 && importTarget!=null) {
                java.io.InputStream in=new java.io.FileInputStream(importTarget);
                java.io.OutputStream out=getContentResolver().openOutputStream(data.getData());
                try { byte[] b=new byte[8192]; int count; while((count=in.read(b))>0) out.write(b,0,count); }
                finally { in.close(); if(out!=null) out.close(); }
                Toast.makeText(this,"Exported "+importTarget.getName(),Toast.LENGTH_SHORT).show();
            }
        } catch(Exception e) { Toast.makeText(this,"File operation failed: "+e.getMessage(),Toast.LENGTH_LONG).show(); }
    }

    private void showNewComponentDialog(File directory) {
        final String[] types={"folder","class","interface","enum","generic class","activity","xml","kotlin","txt","json"};
        new android.app.AlertDialog.Builder(this).setTitle("New component")
            .setItems(types,(d,which)->{
                if ("folder".equals(types[which])) promptFolderName(directory);
                else promptComponent(directory,types[which]);
            }).setNegativeButton("Cancel",null).show();
    }

    private void promptFolderName(File directory) {
        EditText name = new EditText(this);
        name.setSingleLine(true);
        name.setHint("Folder name");
        new android.app.AlertDialog.Builder(this).setTitle("New folder").setView(name)
            .setNegativeButton("Cancel", null)
            .setPositiveButton("Create", (dialog, which) -> {
                String value = name.getText().toString().trim();
                if (value.isEmpty() || value.contains("/") || value.contains("\\") ||
                    value.equals(".") || value.equals("..")) {
                    Toast.makeText(this, "Enter a valid folder name.", Toast.LENGTH_LONG).show();
                    return;
                }
                File folder = new File(directory, value);
                if (folder.exists()) {
                    Toast.makeText(this, "A file or folder with this name already exists.", Toast.LENGTH_LONG).show();
                    return;
                }
                if (folder.mkdirs()) {
                    Toast.makeText(this, "Folder created.", Toast.LENGTH_SHORT).show();
                    showDrawer();
                } else Toast.makeText(this, "Could not create folder.", Toast.LENGTH_LONG).show();
            }).show();
    }

    private void promptComponent(File directory,String type) {
        LinearLayout form=new LinearLayout(this); form.setOrientation(LinearLayout.VERTICAL); form.setPadding(dp(18),dp(8),dp(18),dp(4));
        EditText name=new EditText(this); name.setSingleLine(true); name.setHint(type.equals("xml")?"layout_name":"ComponentName"); form.addView(name);
        android.widget.Spinner access=new android.widget.Spinner(this);
        String[] accessValues={"public","package-private"};
        access.setAdapter(new ArrayAdapter<String>(this,android.R.layout.simple_spinner_dropdown_item,accessValues));
        if(type.equals("xml")||type.equals("txt")||type.equals("json")||type.equals("kotlin")) access.setVisibility(View.GONE);
        form.addView(access);
        android.widget.CheckBox main=new android.widget.CheckBox(this); main.setText("Create with main() method"); main.setTextColor(Color.WHITE);
        main.setVisibility(type.equals("class")||type.equals("generic class")?View.VISIBLE:View.GONE); form.addView(main);
        android.widget.CheckBox onCreate=new android.widget.CheckBox(this); onCreate.setText("Activity includes onCreate()"); onCreate.setTextColor(Color.WHITE);
        onCreate.setChecked(true); onCreate.setVisibility(type.equals("activity")?View.VISIBLE:View.GONE); form.addView(onCreate);
        new android.app.AlertDialog.Builder(this).setTitle("Create "+type).setView(form)
            .setNegativeButton("Cancel",null).setPositiveButton("Create",(d,w)->createComponent(directory,type,name.getText().toString().trim(),accessValues[access.getSelectedItemPosition()],main.isChecked(),onCreate.isChecked())).show();
    }

    private void createComponent(File directory,String type,String name,String access,boolean withMain,boolean withOnCreate) {
        boolean sourceType=type.equals("class")||type.equals("interface")||type.equals("enum")||type.equals("generic class")||type.equals("activity")||type.equals("kotlin");
        if(name.isEmpty() || (sourceType && !name.matches("[A-Za-z_][A-Za-z0-9_]*")) || (!sourceType && !name.matches("[A-Za-z0-9_.-]+"))) {
            Toast.makeText(this,"Enter a valid component name.",Toast.LENGTH_LONG).show(); return;
        }
        File base=directory;
        String ext;
        boolean kotlin=type.equals("kotlin");
        String pkg=readPackageFromProject();
        if(type.equals("xml")) base=findProjectFolder("res/layout");
        else if(type.equals("txt") || type.equals("json")) { /* keep selected directory */ }
        else {
            File sourceRoot = kotlin ? findProjectFolder("src/main/kotlin") : null;
            if(sourceRoot==null) sourceRoot=findProjectFolder("src/main/java");
            if(sourceRoot==null) sourceRoot=directory;
            base=new File(sourceRoot,pkg.replace(".",File.separator));
        }
        if(base==null) base=directory;
        if(!base.exists() && !base.mkdirs()) {
            Toast.makeText(this,"Cannot create destination folder.",Toast.LENGTH_LONG).show(); return;
        }
        File dest=new File(base,name+(type.equals("xml")?".xml":type.equals("txt")?".txt":type.equals("json")?".json":kotlin?".kt":".java"));
        if(dest.exists()) { Toast.makeText(this,"Component already exists.",Toast.LENGTH_SHORT).show(); return; }
        String modifier="package-private".equals(access)?"":access+" ";
        String source="";
        if(type.equals("xml")) source="<?xml version=\"1.0\" encoding=\"utf-8\"?>\n<LinearLayout xmlns:android=\"http://schemas.android.com/apk/res/android\" android:layout_width=\"match_parent\" android:layout_height=\"match_parent\" android:orientation=\"vertical\">\n</LinearLayout>\n";
        else if(type.equals("txt")) source="";
        else if(type.equals("json")) source="{\n  \"name\": \""+name+"\"\n}\n";
        else if(kotlin) source="package "+pkg+"\n\nclass "+name+" {\n}\n";
        else if(type.equals("interface")) source="package "+pkg+";\n\n"+modifier+"interface "+name+" {\n}\n";
        else if(type.equals("enum")) source="package "+pkg+";\n\n"+modifier+"enum "+name+" {\n    ;\n}\n";
        else if(type.equals("activity")) source="package "+pkg+";\n\n"+modifier+"class "+name+" extends android.app.Activity {\n"+(withOnCreate?"    @Override\n    protected void onCreate(android.os.Bundle savedInstanceState) {\n        super.onCreate(savedInstanceState);\n    }\n":"")+"}\n";
        else source="package "+pkg+";\n\n"+modifier+"class "+name+(type.equals("generic class")?"<T>":"")+" {\n"+(withMain?"    public static void main(String[] args) {\n    }\n":"")+"}\n";
        try { FileOutputStream out=new FileOutputStream(dest); try{out.write(source.getBytes(StandardCharsets.UTF_8));}finally{out.close();}
            openInTab(dest); showDrawer(); Toast.makeText(this,"Created "+dest.getName(),Toast.LENGTH_SHORT).show();
        } catch(Exception e){Toast.makeText(this,"Create failed: "+e.getMessage(),Toast.LENGTH_LONG).show();}
    }

    private File findProjectFolder(String suffix) {
        File[] found=new File[1]; findFolder(projectRoot,suffix,found); return found[0];
    }
    private void findFolder(File dir,String suffix,File[] found) {
        if(found[0]!=null)return;
        if(dir.getPath().replace(File.separatorChar,'/').endsWith(suffix)){found[0]=dir;return;}
        File[] children=dir.listFiles(); if(children!=null)for(File f:children)if(f.isDirectory())findFolder(f,suffix,found);
    }
    private String readPackageFromProject() {
        File marker=new File(projectRoot,".ideplus-project");
        try { java.io.BufferedReader r=new java.io.BufferedReader(new java.io.FileReader(marker)); try {String line;while((line=r.readLine())!=null)if(line.startsWith("package="))return line.substring(8).trim();}finally{r.close();} } catch(Exception ignored){}
        return "com.example.app";
    }

    private void updateCompletionContext(Editable editable) {
        if (codeEditor == null || activeFile() == null) return;
        int cursor = codeEditor.getSelectionStart();
        if (cursor < 0 || cursor > editable.length()) cursor = editable.length();

        int tokenStart = cursor;
        while (tokenStart > 0) {
            char ch = editable.charAt(tokenStart - 1);
            if (Character.isLetterOrDigit(ch) || ch == '_' || ch == '$' || ch == ':') tokenStart--;
            else break;
        }
        String prefix = editable.subSequence(tokenStart, cursor).toString();
        char beforeToken = tokenStart > 0 ? editable.charAt(tokenStart - 1) : '\0';
        String ext = extension(activeFile());
        String mode;

        if ("xml".equals(ext)) {
            String beforeCursor = editable.subSequence(0, cursor).toString();
            int openTag = beforeCursor.lastIndexOf('<');
            int closeTag = beforeCursor.lastIndexOf('>');
            if (openTag > closeTag) {
                mode = beforeToken == '<' ? "xml-tag" : "xml-attr";
            } else {
                mode = "xml";
            }
        } else if (beforeToken == '.') {
            mode = "member";
        } else if (beforeToken == '@') {
            mode = "annotation";
        } else if ("kt".equals(ext) || "kts".equals(ext)) {
            mode = "kotlin";
        } else {
            mode = "java";
        }

        if (!mode.equals(activeCompletionMode)) {
            activeCompletionMode = mode;
            completionAdapter = new ArrayAdapter<String>(this,
                android.R.layout.simple_dropdown_item_1line, completionWords(mode));
            codeEditor.setAdapter(completionAdapter);
        }
        if (prefix.length() >= 1 && completionAdapter != null) {
            completionAdapter.getFilter().filter(prefix, count -> {
                if (count > 0 && codeEditor != null && codeEditor.hasFocus()) codeEditor.showDropDown();
                else if (codeEditor != null) codeEditor.dismissDropDown();
            });
        } else if (codeEditor != null) {
            codeEditor.dismissDropDown();
        }
    }

    private String[] completionWords(String mode) {
        if ("xml-tag".equals(mode)) return new String[] {
            "LinearLayout", "RelativeLayout", "FrameLayout", "ConstraintLayout",
            "TextView", "EditText", "Button", "ImageView", "ImageButton",
            "ScrollView", "HorizontalScrollView", "RecyclerView", "ProgressBar",
            "Switch", "CheckBox", "RadioButton", "androidx.cardview.widget.CardView"
        };
        if ("xml-attr".equals(mode)) return new String[] {
            "android:layout_width", "android:layout_height", "android:id",
            "android:orientation", "android:gravity", "android:layout_gravity",
            "android:text", "android:textSize", "android:textColor",
            "android:background", "android:padding", "android:paddingStart",
            "android:paddingEnd", "android:margin", "android:layout_margin",
            "android:hint", "android:src", "android:contentDescription",
            "android:visibility", "android:clickable", "android:focusable",
            "match_parent", "wrap_content"
        };
        if ("xml".equals(mode)) return new String[] {
            "LinearLayout", "ConstraintLayout", "FrameLayout", "TextView", "EditText",
            "Button", "ImageView", "ScrollView", "android:layout_width",
            "android:layout_height", "android:id", "android:orientation",
            "match_parent", "wrap_content"
        };
        if ("member".equals(mode)) return new String[] {
            "setText(", "getText()", "setTextColor(", "setTextSize(",
            "setOnClickListener(", "setVisibility(", "setEnabled(",
            "setBackground(", "setBackgroundColor(", "setPadding(",
            "findViewById(", "getContext()", "getResources()",
            "length()", "isEmpty()", "equals(", "toString()",
            "add(", "remove(", "clear()", "size()", "get("
        };
        if ("annotation".equals(mode)) return new String[] {
            "Override", "Deprecated", "SuppressWarnings", "Nullable", "NonNull",
            "Keep", "RequiresApi", "TargetApi"
        };
        if ("kotlin".equals(mode)) return new String[] {
            "fun", "val", "var", "class", "object", "interface", "enum",
            "data", "sealed", "abstract", "override", "private", "public",
            "protected", "internal", "return", "if", "else", "when", "for",
            "while", "in", "is", "as", "this", "super", "null", "true", "false",
            "suspend", "lateinit", "companion", "init", "by", "try", "catch",
            "Activity", "Bundle", "onCreate", "setContentView", "findViewById"
        };
        return new String[] {
            "public", "private", "protected", "class", "interface", "enum",
            "void", "int", "long", "float", "double", "boolean", "String",
            "char", "byte", "short", "return", "if", "else", "for", "while",
            "switch", "case", "try", "catch", "finally", "throw", "throws",
            "new", "this", "super", "static", "final", "abstract", "package",
            "import", "extends", "implements", "Activity", "AppCompatActivity",
            "Bundle", "View", "TextView", "EditText", "Button", "LinearLayout",
            "OnClickListener", "onCreate", "setContentView", "findViewById",
            "setOnClickListener", "getApplicationContext", "Intent", "Toast",
            "ArrayList", "HashMap", "Runnable", "Override", "Deprecated"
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
            tab.setSingleLine(true);
            tab.setEllipsize(android.text.TextUtils.TruncateAt.END);
            tab.setPadding(dp(8), dp(6), dp(8), dp(6));
            tab.setBackgroundColor(selected ? Color.rgb(37, 58, 91) : Color.rgb(18, 28, 45));
            LinearLayout.LayoutParams p = new LinearLayout.LayoutParams(dp(116), -2);
            p.setMargins(dp(2), dp(2), dp(2), dp(2));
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
        suppressHistory = true;
        codeEditor.setText(text);
        suppressHistory = false;
        undoHistory.clear();
        redoHistory.clear();
        updateUndoRedoButtons();
        filenameLabel.setText(file.getName());
        updateLineNumbers(codeEditor.getText());
        codeEditor.setSelection(codeEditor.length());
        highlight(codeEditor.getText());
    }

    private void updateLineNumbers(CharSequence source) {
        if (lineNumbers == null) return;
        int count = 1;
        for (int i = 0; i < source.length(); i++) if (source.charAt(i) == '\n') count++;
        StringBuilder numbers = new StringBuilder();
        for (int i = 1; i <= count; i++) {
            numbers.append(i);
            if (i < count) numbers.append('\n');
        }
        lineNumbers.setText(numbers.toString());
    }

    private void addSymbolBar(LinearLayout page) {
        android.widget.HorizontalScrollView scroll = new android.widget.HorizontalScrollView(this);
        scroll.setHorizontalScrollBarEnabled(false);
        scroll.setLayoutDirection(View.LAYOUT_DIRECTION_LTR);
        scroll.setTextDirection(View.TEXT_DIRECTION_LTR);
        LinearLayout keys = new LinearLayout(this);
        keys.setOrientation(LinearLayout.HORIZONTAL);
        keys.setLayoutDirection(View.LAYOUT_DIRECTION_LTR);
        keys.setTextDirection(View.TEXT_DIRECTION_LTR);
        keys.setGravity(Gravity.CENTER_VERTICAL);
        keys.setPadding(dp(2), dp(3), dp(2), dp(3));
        TextView tabKey = label("→", 19, Color.WHITE, true);
        tabKey.setGravity(Gravity.CENTER);
        tabKey.setLayoutDirection(View.LAYOUT_DIRECTION_LTR);
        tabKey.setTextDirection(View.TEXT_DIRECTION_LTR);
        tabKey.setPadding(dp(12), dp(8), dp(12), dp(8));
        tabKey.setMinWidth(dp(44));
        tabKey.setBackgroundColor(Color.rgb(37, 99, 235));
        LinearLayout.LayoutParams tabKeyParams = new LinearLayout.LayoutParams(-2, dp(42));
        tabKeyParams.setMargins(dp(2), 0, dp(4), 0);
        keys.addView(tabKey, tabKeyParams);
        tabKey.setOnClickListener(v -> insertEditorText("    "));

        // Ordered from most frequently used beside TAB to less frequently used at the far end.
        String[] symbols = {"(", ")", "{", "}", "[", "]", ";", ".", "=", "\"", "'", ":",
            ",", "+", "-", "*", "/", "%", "&&", "||", "!", "?", "@", "#", "$",
            "<", ">", "_", "->", "=>", "\\", "|", "&", "^", "~", "==" , "!="};
        for (String symbol : symbols) {
            TextView key = label(symbol, 14, Color.WHITE, true);
            key.setGravity(Gravity.CENTER);
            key.setLayoutDirection(View.LAYOUT_DIRECTION_LTR);
            key.setTextDirection(View.TEXT_DIRECTION_LTR);
            key.setPadding(dp(9), dp(8), dp(9), dp(8));
            key.setMinWidth(dp(38));
            key.setBackgroundColor(Color.rgb(30, 41, 59));
            LinearLayout.LayoutParams kp = new LinearLayout.LayoutParams(-2, dp(42));
            kp.setMargins(dp(2), 0, dp(2), 0);
            keys.addView(key, kp);
            key.setOnClickListener(v -> {
                if ("\"".equals(symbol) || "'".equals(symbol)) {
                    insertEditorPair(symbol);
                } else if ("(".equals(symbol) || ")".equals(symbol) ||
                    "{".equals(symbol) || "}".equals(symbol) ||
                    "[".equals(symbol) || "]".equals(symbol) ||
                    "<".equals(symbol) || ">".equals(symbol)) {
                    insertBracketPair(symbol);
                } else {
                    insertEditorText(symbol);
                }
            });
        }
        scroll.addView(keys);
        LinearLayout.LayoutParams sp = new LinearLayout.LayoutParams(-1, dp(48));
        sp.topMargin = dp(4);
        page.addView(scroll, sp);
    }

    private void insertEditorText(String value) {
        if (codeEditor == null) return;
        codeEditor.requestFocus();
        Editable editable = codeEditor.getText();
        int start = Math.max(0, codeEditor.getSelectionStart());
        int end = Math.max(start, codeEditor.getSelectionEnd());
        editable.replace(start, end, value);
        codeEditor.setSelection(start + value.length());
    }

    private void insertEditorPair(String quote) {
        if (codeEditor == null) return;
        codeEditor.requestFocus();
        Editable editable = codeEditor.getText();
        int start = Math.max(0, codeEditor.getSelectionStart());
        int end = Math.max(start, codeEditor.getSelectionEnd());
        editable.replace(start, end, quote + quote);
        codeEditor.setSelection(start + quote.length());
    }

    private void insertBracketPair(String selectedBracket) {
        String pair;
        if ("(".equals(selectedBracket) || ")".equals(selectedBracket)) pair = "()";
        else if ("{".equals(selectedBracket) || "}".equals(selectedBracket)) pair = "{}";
        else if ("[".equals(selectedBracket) || "]".equals(selectedBracket)) pair = "[]";
        else pair = "<>";
        if (codeEditor == null) return;
        codeEditor.requestFocus();
        Editable editable = codeEditor.getText();
        int start = Math.max(0, codeEditor.getSelectionStart());
        int end = Math.max(start, codeEditor.getSelectionEnd());
        editable.replace(start, end, pair);
        codeEditor.setSelection(start + 1);
    }

    private void updateUndoRedoButtons() {
        if (undoButton != null) {
            boolean canUndo = !undoHistory.isEmpty();
            undoButton.setEnabled(canUndo);
            undoButton.setTextColor(canUndo ? Color.WHITE : Color.rgb(71, 85, 105));
            undoButton.setAlpha(canUndo ? 1f : 0.55f);
        }
        if (redoButton != null) {
            boolean canRedo = !redoHistory.isEmpty();
            redoButton.setEnabled(canRedo);
            redoButton.setTextColor(canRedo ? Color.WHITE : Color.rgb(71, 85, 105));
            redoButton.setAlpha(canRedo ? 1f : 0.55f);
        }
    }

    private void undoEdit() {
        if (undoHistory.isEmpty()) {
            Toast.makeText(this, "Nothing to undo", Toast.LENGTH_SHORT).show();
            return;
        }
        redoHistory.push(codeEditor.getText().toString());
        restoreEditorText(undoHistory.pop());
        updateUndoRedoButtons();
    }

    private void redoEdit() {
        if (redoHistory.isEmpty()) {
            Toast.makeText(this, "Nothing to redo", Toast.LENGTH_SHORT).show();
            return;
        }
        undoHistory.push(codeEditor.getText().toString());
        restoreEditorText(redoHistory.pop());
        updateUndoRedoButtons();
    }

    private void restoreEditorText(String value) {
        int cursor = Math.max(0, codeEditor.getSelectionStart());
        suppressHistory = true;
        codeEditor.setText(value);
        codeEditor.setSelection(Math.min(cursor, codeEditor.length()));
        suppressHistory = false;
        saveCurrentBuffer();
        highlight(codeEditor.getText());
        updateLineNumbers(codeEditor.getText());
        updateUndoRedoButtons();
    }

    private void saveCurrentBuffer() {
        File file = activeFile();
        if (file != null && codeEditor != null) {
            buffers.put(file.getAbsolutePath(), codeEditor.getText().toString());
        }
    }

    private void installSyntaxHighlighting() {
        codeEditor.addTextChangedListener(new TextWatcher() {
            @Override public void beforeTextChanged(CharSequence s, int start, int count, int after) {
                pendingHistoryText = s.toString();
            }
            @Override public void onTextChanged(CharSequence s, int start, int before, int count) { }
            @Override public void afterTextChanged(Editable editable) {
                if (!suppressHistory && pendingHistoryText != null &&
                    !pendingHistoryText.equals(editable.toString())) {
                    undoHistory.push(pendingHistoryText);
                    while (undoHistory.size() > 100) undoHistory.removeLast();
                    redoHistory.clear();
                }
                pendingHistoryText = null;
                updateUndoRedoButtons();
                saveCurrentBuffer();
                updateLineNumbers(editable);
                if (!highlighting) highlight(editable);
                updateCompletionContext(editable);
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
        // Re-assert LTR every time the scrolling mode changes. START follows the
        // device locale and can incorrectly resolve to RIGHT on Arabic devices.
        codeEditor.setTextDirection(View.TEXT_DIRECTION_LTR);
        codeEditor.setLayoutDirection(View.LAYOUT_DIRECTION_LTR);
        codeEditor.setGravity(Gravity.TOP | Gravity.LEFT);
        wordWrap = !wordWrap;
        codeEditor.setHorizontallyScrolling(!wordWrap);
        codeEditor.setHorizontalScrollBarEnabled(!wordWrap);
        codeEditor.setOverScrollMode(View.OVER_SCROLL_IF_CONTENT_SCROLLS);
        codeEditor.requestLayout();
        codeEditor.invalidate();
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
