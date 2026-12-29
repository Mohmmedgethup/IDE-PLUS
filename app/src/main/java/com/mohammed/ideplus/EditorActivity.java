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
import android.view.MotionEvent;
import android.view.ScaleGestureDetector;
import android.view.View;
import android.view.inputmethod.EditorInfo;
import android.view.inputmethod.InputConnection;
import android.view.inputmethod.InputConnectionWrapper;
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
    private TextView filePathLabel;
    private TextView wrapButton;
    private TextView undoButton;
    private TextView redoButton;
    private File projectRoot;
    private File selectedTreeItem;
    private final ArrayList<File> openFiles = new ArrayList<>();
    private final Map<String, String> buffers = new HashMap<>();
    private final Set<String> expandedDirectories = new HashSet<>();
    private int activeIndex = -1;
    private boolean highlighting;
    private boolean wordWrap = false;
    private ArrayAdapter<String> completionAdapter;
    private String activeCompletionMode = "";
    private final ArrayDeque<String> undoHistory = new ArrayDeque<>();
    private final ArrayDeque<String> redoHistory = new ArrayDeque<>();
    private boolean suppressHistory;
    private boolean applyingCompletion;
    private ScaleGestureDetector scaleGestureDetector;
    private float editorTextSizeSp = 14f;
    private int completionRequestId;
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
        editorTextSizeSp = Math.max(8f, Math.min(32f,
            getPreferences(MODE_PRIVATE).getFloat("editor_text_size_sp", 14f)));
        expandTreeAncestors(activeFile() == null ? projectRoot : activeFile().getParentFile());
        createScreen();
        renderTabs();
        loadActiveFile();
        installSyntaxHighlighting();
        getWindow().setSoftInputMode(android.view.WindowManager.LayoutParams.SOFT_INPUT_ADJUST_RESIZE);
    }

    @Override protected void onResume() {
        super.onResume();
        refreshProjectTreeIfVisible();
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
    private LinearLayout projectsContent;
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
        TextView drawerButton = label("☰", 21, Color.WHITE, true);
        drawerButton.setGravity(Gravity.CENTER);
        toolbar.addView(drawerButton, new LinearLayout.LayoutParams(dp(38), dp(46)));
        drawerButton.setOnClickListener(v -> showDrawer());

        filenameLabel = label("", 14, Color.WHITE, true);
        toolbar.addView(filenameLabel, new LinearLayout.LayoutParams(0, -2, 1));
        TextView save = label("💾", 19, Color.WHITE, true);
        save.setGravity(Gravity.CENTER);
        save.setContentDescription("Save file");
        save.setPadding(dp(10), dp(7), dp(10), dp(7));
        save.setBackgroundColor(Color.rgb(37, 99, 235));
        toolbar.addView(save, new LinearLayout.LayoutParams(dp(42), dp(40)));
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

        wrapButton = label("H-SCROLL", 11, Color.WHITE, true);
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

        filePathLabel = label("", 10, Color.rgb(125, 155, 190), false);
        filePathLabel.setLayoutDirection(View.LAYOUT_DIRECTION_LTR);
        filePathLabel.setTextDirection(View.TEXT_DIRECTION_LTR);
        filePathLabel.setSingleLine(true);
        filePathLabel.setEllipsize(android.text.TextUtils.TruncateAt.MIDDLE);
        filePathLabel.setPadding(dp(8), dp(5), dp(8), dp(7));
        filePathLabel.setBackgroundColor(Color.rgb(15, 23, 42));
        page.addView(filePathLabel, new LinearLayout.LayoutParams(-1, -2));

        LinearLayout editorRow = new LinearLayout(this);
        editorRow.setOrientation(LinearLayout.HORIZONTAL);
        editorRow.setLayoutDirection(View.LAYOUT_DIRECTION_LTR);
        editorRow.setTextDirection(View.TEXT_DIRECTION_LTR);
        editorRow.setBackgroundColor(Color.rgb(15, 23, 42));
        lineNumbers = new TextView(this);
        lineNumbers.setText("1");
        lineNumbers.setTextColor(Color.rgb(100, 116, 139));
        lineNumbers.setTextSize(editorTextSizeSp);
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
                String selected = suggestion == null ? "" : suggestion.toString();
                applyingCompletion = true;
                try {
                    editable.replace(start, end, selected);
                    int afterWord = start + selected.length();
                    boolean wordEnding = selected.length() > 0 &&
                        (Character.isLetterOrDigit(selected.charAt(selected.length() - 1)) ||
                         selected.charAt(selected.length() - 1) == '_' ||
                         selected.charAt(selected.length() - 1) == ':' );
                    if (wordEnding && (afterWord >= editable.length() ||
                        !Character.isWhitespace(editable.charAt(afterWord)))) {
                        editable.insert(afterWord, " ");
                        afterWord++;
                    }
                    setSelection(afterWord);
                } finally {
                    applyingCompletion = false;
                    completionRequestId++;
                    dismissDropDown();
                }
            }
            @Override public InputConnection onCreateInputConnection(EditorInfo outAttrs) {
                InputConnection target = super.onCreateInputConnection(outAttrs);
                if (target == null) return null;
                return new InputConnectionWrapper(target, true) {
                    @Override public boolean commitText(CharSequence text, int newCursorPosition) {
                        if (isEnterText(text)) {
                            handleEditorEnter();
                            return true;
                        }
                        return super.commitText(text, newCursorPosition);
                    }
                    @Override public boolean sendKeyEvent(android.view.KeyEvent event) {
                        if (event != null && event.getKeyCode() == android.view.KeyEvent.KEYCODE_ENTER) {
                            if (event.getAction() == android.view.KeyEvent.ACTION_DOWN) handleEditorEnter();
                            return true;
                        }
                        return super.sendKeyEvent(event);
                    }
                };
            }
            @Override public boolean onTouchEvent(MotionEvent event) {
                if (scaleGestureDetector != null) {
                    scaleGestureDetector.onTouchEvent(event);
                    if (scaleGestureDetector.isInProgress() || event.getPointerCount() > 1) return true;
                }
                return super.onTouchEvent(event);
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
        codeEditor.setTextSize(editorTextSizeSp);
        scaleGestureDetector = new ScaleGestureDetector(this,
            new ScaleGestureDetector.SimpleOnScaleGestureListener() {
                @Override public boolean onScale(ScaleGestureDetector detector) {
                    float nextSize = editorTextSizeSp * detector.getScaleFactor();
                    if (Math.abs(nextSize - editorTextSizeSp) >= 0.15f) {
                        applyEditorTextSize(nextSize);
                    }
                    return true;
                }
                @Override public void onScaleEnd(ScaleGestureDetector detector) {
                    getPreferences(MODE_PRIVATE).edit()
                        .putFloat("editor_text_size_sp", editorTextSizeSp).apply();
                }
            });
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
        codeEditor.setHorizontallyScrolling(true);
        codeEditor.setHorizontalScrollBarEnabled(true);
        codeEditor.setDropDownHeight(dp(180));
        codeEditor.setOnItemClickListener((parent, view, position, id) -> {
            completionRequestId++;
            codeEditor.dismissDropDown();
            saveCurrentBuffer();
            highlight(codeEditor.getText());
        });
        codeEditor.setOnKeyListener((v, keyCode, event) -> {
            if (event.getAction() != android.view.KeyEvent.ACTION_DOWN) return false;
            if (keyCode == android.view.KeyEvent.KEYCODE_DEL ||
                keyCode == android.view.KeyEvent.KEYCODE_FORWARD_DEL) {
                if (deletePairedSymbol(keyCode == android.view.KeyEvent.KEYCODE_FORWARD_DEL)) return true;
            }
            if (keyCode == android.view.KeyEvent.KEYCODE_ENTER) {
                codeEditor.dismissDropDown();
                handleEditorEnter();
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

        LinearLayout drawerPanel = new LinearLayout(this);
        drawerPanel.setOrientation(LinearLayout.VERTICAL);
        drawerPanel.setLayoutDirection(View.LAYOUT_DIRECTION_LTR);
        drawerPanel.setBackgroundColor(Color.rgb(17, 27, 45));

        int projectsHeight = (int) (getResources().getDisplayMetrics().heightPixels * 0.25f);
        LinearLayout projectsSection = new LinearLayout(this);
        projectsSection.setOrientation(LinearLayout.VERTICAL);
        projectsSection.setPadding(dp(14), dp(12), dp(10), dp(8));
        projectsSection.setBackgroundColor(Color.rgb(20, 34, 55));
        LinearLayout projectsHeader = new LinearLayout(this);
        projectsHeader.setOrientation(LinearLayout.HORIZONTAL);
        projectsHeader.setGravity(Gravity.CENTER_VERTICAL);
        TextView projectsHeading = label("MY PROJECTS", 13, Color.WHITE, true);
        projectsHeading.setPadding(dp(8), dp(3), dp(8), dp(8));
        projectsHeader.addView(projectsHeading, new LinearLayout.LayoutParams(0, -2, 1));
        TextView addProjectButton = drawerAddButton();
        addProjectButton.setContentDescription("Create new project");
        projectsHeader.addView(addProjectButton, new LinearLayout.LayoutParams(dp(36), dp(34)));
        addProjectButton.setOnClickListener(v ->
            startActivity(new Intent(EditorActivity.this, ProjectActivity.class)));
        projectsSection.addView(projectsHeader, new LinearLayout.LayoutParams(-1, -2));
        android.widget.ScrollView projectsScroll = new android.widget.ScrollView(this);
        projectsScroll.setFillViewport(false);
        projectsScroll.setVerticalScrollBarEnabled(false);
        projectsContent = new LinearLayout(this);
        projectsContent.setOrientation(LinearLayout.VERTICAL);
        projectsContent.setLayoutDirection(View.LAYOUT_DIRECTION_LTR);
        projectsScroll.addView(projectsContent);
        projectsSection.addView(projectsScroll, new LinearLayout.LayoutParams(-1, 0, 1));
        drawerPanel.addView(projectsSection, new LinearLayout.LayoutParams(-1, projectsHeight));

        android.widget.ScrollView drawerScroll = new android.widget.ScrollView(this);
        drawerScroll.setLayoutDirection(View.LAYOUT_DIRECTION_LTR);
        drawerScroll.setFillViewport(true);
        drawerContent = new LinearLayout(this);
        drawerContent.setLayoutDirection(View.LAYOUT_DIRECTION_LTR);
        drawerContent.setOrientation(LinearLayout.VERTICAL);
        drawerContent.setPadding(dp(14), dp(12), dp(10), dp(20));
        drawerContent.setBackgroundColor(Color.rgb(17, 27, 45));
        drawerScroll.addView(drawerContent);
        drawerPanel.addView(drawerScroll, new LinearLayout.LayoutParams(-1, 0, 1));

        android.widget.FrameLayout.LayoutParams drawerParams =
            new android.widget.FrameLayout.LayoutParams(dp(300), -1, Gravity.LEFT);
        drawerPanel.setVisibility(View.GONE);
        rootFrame.addView(drawerPanel, drawerParams);
        drawerPanel.setTag("IDEPLUS_DRAWER");
        drawerContent.setTag(drawerPanel);
        setContentView(rootFrame);
    }

    private void showDrawer() {
        android.view.View drawer = (android.view.View) drawerContent.getTag();
        projectsContent.removeAllViews();
        File projectsRoot = projectRoot.getParentFile();
        File[] projects = projectsRoot == null ? null : projectsRoot.listFiles();
        boolean foundProject = false;
        if (projects != null) {
            java.util.Arrays.sort(projects, (a, b) -> a.getName().compareToIgnoreCase(b.getName()));
            for (File project : projects) {
                if (project.isDirectory() && new File(project, ".ideplus-project").isFile()) {
                    addProjectShortcut(project);
                    foundProject = true;
                }
            }
        }
        if (!foundProject) addProjectShortcut(projectRoot);

        drawerContent.removeAllViews();
        LinearLayout filesHeader = new LinearLayout(this);
        filesHeader.setOrientation(LinearLayout.HORIZONTAL);
        filesHeader.setGravity(Gravity.CENTER_VERTICAL);
        TextView heading = label("MY PROJECT FILES", 13, Color.WHITE, true);
        heading.setPadding(dp(8), dp(3), dp(8), dp(8));
        filesHeader.addView(heading, new LinearLayout.LayoutParams(0, -2, 1));
        TextView addFileButton = drawerAddButton();
        addFileButton.setContentDescription("Create file or folder");
        filesHeader.addView(addFileButton, new LinearLayout.LayoutParams(dp(36), dp(34)));
        addFileButton.setOnClickListener(v -> showNewComponentDialog(getNewComponentTarget()));
        drawerContent.addView(filesHeader, new LinearLayout.LayoutParams(-1, -2));
        android.view.View drawerSurface = (android.view.View) drawerContent.getTag();
        drawerSurface.setLongClickable(true);
        drawerSurface.setOnLongClickListener(v -> true);
        drawerContent.setLongClickable(true);
        drawerContent.setOnLongClickListener(v -> true);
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

    private TextView drawerAddButton() {
        TextView button = label("+", 23, Color.WHITE, true);
        button.setGravity(Gravity.CENTER);
        android.graphics.drawable.GradientDrawable background = new android.graphics.drawable.GradientDrawable();
        background.setColor(Color.rgb(37, 99, 235));
        background.setCornerRadius(dp(9));
        button.setBackground(background);
        button.setFocusable(true);
        return button;
    }

    private File getNewComponentTarget() {
        if (selectedTreeItem != null) {
            return selectedTreeItem.isDirectory()
                ? selectedTreeItem : selectedTreeItem.getParentFile();
        }
        File active = activeFile();
        return active == null ? projectRoot : active.getParentFile();
    }

    private void addProjectShortcut(File project) {
        boolean selected = project.getAbsoluteFile().equals(projectRoot.getAbsoluteFile());
        TextView item = label((selected ? "●  " : "▸  ") + project.getName(), 12,
            selected ? Color.WHITE : Color.rgb(191, 219, 254), selected);
        item.setSingleLine(true);
        item.setEllipsize(android.text.TextUtils.TruncateAt.MIDDLE);
        item.setPadding(dp(9), dp(8), dp(7), dp(8));
        item.setBackgroundColor(selected ? Color.rgb(37, 58, 91) : Color.TRANSPARENT);
        projectsContent.addView(item, new LinearLayout.LayoutParams(-1, -2));
        item.setOnClickListener(v -> {
            if (selected) return;
            File main = findNamedFile(project, "MainActivity.java");
            if (main == null) main = findNamedFile(project, "MainActivity.kt");
            if (main == null || !main.isFile()) {
                Toast.makeText(this, "No MainActivity found in " + project.getName(), Toast.LENGTH_SHORT).show();
                return;
            }
            try {
                ArrayList<String> initial = new ArrayList<>();
                initial.add(main.getCanonicalPath());
                File layout = new File(project, "app/src/main/res/layout/activity_main.xml");
                if (!layout.isFile()) layout = new File(project, "src/main/res/layout/activity_main.xml");
                if (layout.isFile()) initial.add(layout.getCanonicalPath());
                Intent intent = new Intent(this, EditorActivity.class);
                intent.putExtra(EXTRA_FILE_PATH, main.getCanonicalPath());
                intent.putExtra(EXTRA_PROJECT_ROOT, project.getCanonicalPath());
                intent.putExtra(EXTRA_INITIAL_FILES, initial.toArray(new String[0]));
                startActivity(intent);
                finish();
            } catch (IOException e) {
                Toast.makeText(this, "Cannot open project: " + e.getMessage(), Toast.LENGTH_LONG).show();
            }
        });
    }

    private void refreshProjectTreeIfVisible() {
        if (drawerContent == null) return;
        android.view.View drawer = (android.view.View) drawerContent.getTag();
        if (drawer != null && drawer.getVisibility() == View.VISIBLE) showDrawer();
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

    private String treePathKey(File file) {
        if (file == null) return "";
        try { return file.getCanonicalPath(); }
        catch (IOException e) { return file.getAbsolutePath(); }
    }

    private void addTreeEntries(File directory, LinearLayout parent, int depth) {
        File[] children = directory.listFiles();
        if (children == null) return;
        java.util.Arrays.sort(children, (a, b) -> {
            if (a.isDirectory() != b.isDirectory()) return a.isDirectory() ? -1 : 1;
            return a.getName().compareToIgnoreCase(b.getName());
        });

        for (File child : children) {
            if (child.getName().equals(".ideplus-project") || child.getName().equals(".git")) continue;

            boolean folder = child.isDirectory();
            String childKey = treePathKey(child);
            boolean expanded = folder && expandedDirectories.contains(childKey);

            // A folder is one visual tree node: its row and its children share
            // this vertical container. Files remain direct children of the
            // current folder node. This prevents child rows from becoming
            // siblings of unrelated files in the outer project list.
            LinearLayout folderNode = null;
            LinearLayout rowParent = parent;
            if (folder) {
                folderNode = new LinearLayout(this);
                folderNode.setLayoutDirection(View.LAYOUT_DIRECTION_LTR);
                folderNode.setOrientation(LinearLayout.VERTICAL);
                parent.addView(folderNode, new LinearLayout.LayoutParams(-1, -2));
                rowParent = folderNode;
            }

            LinearLayout row = new LinearLayout(this);
            row.setLayoutDirection(View.LAYOUT_DIRECTION_LTR);
            row.setOrientation(LinearLayout.HORIZONTAL);
            row.setGravity(Gravity.CENTER_VERTICAL);
            row.setPadding(dp(8), dp(9), dp(6), dp(9));
            row.setMinimumHeight(dp(40));
            row.setBackgroundColor(child.equals(selectedTreeItem)
                ? Color.rgb(30, 58, 95) : Color.TRANSPARENT);

            String icon = folder
                ? (expanded ? "▾  📂" : "▸  📁")
                : fileIcon(child);
            TextView name = label(icon + "  " + child.getName(), 13,
                folder ? Color.rgb(191, 219, 254) : Color.rgb(226, 232, 240), folder);
            name.setLayoutDirection(View.LAYOUT_DIRECTION_LTR);
            name.setTextDirection(View.TEXT_DIRECTION_LTR);
            name.setSingleLine(true);
            name.setEllipsize(android.text.TextUtils.TruncateAt.MIDDLE);
            row.addView(name, new LinearLayout.LayoutParams(0, -2, 1));
            rowParent.addView(row, new LinearLayout.LayoutParams(-1, -2));

            row.setOnClickListener(v -> {
                selectedTreeItem = child;
                if (folder) {
                    String key = treePathKey(child);
                    if (expandedDirectories.contains(key)) {
                        removeExpandedDirectoryAndDescendants(child);
                    } else {
                        expandedDirectories.add(key);
                    }
                    showDrawer();
                } else {
                    hideDrawer();
                    openInTab(child);
                }
            });

            row.setOnLongClickListener(v -> {
                selectedTreeItem = child;
                if (pendingTransfer != null) startFileDrag(row);
                else showFileActions(child);
                return true;
            });

            row.setOnDragListener((v, event) -> {
                if (folder && event.getAction() == android.view.DragEvent.ACTION_DRAG_STARTED) return true;
                if (folder && event.getAction() == android.view.DragEvent.ACTION_DRAG_ENTERED) {
                    row.setBackgroundColor(Color.rgb(37, 99, 235));
                    return true;
                }
                if (folder && event.getAction() == android.view.DragEvent.ACTION_DRAG_EXITED) {
                    row.setBackgroundColor(child.equals(selectedTreeItem)
                        ? Color.rgb(30, 58, 95) : Color.TRANSPARENT);
                    return true;
                }
                if (folder && event.getAction() == android.view.DragEvent.ACTION_DROP) {
                    row.setBackgroundColor(Color.TRANSPARENT);
                    completeTransfer(child);
                    return true;
                }
                return true;
            });

            if (expanded && folderNode != null) {
                LinearLayout childContainer = new LinearLayout(this);
                childContainer.setLayoutDirection(View.LAYOUT_DIRECTION_LTR);
                childContainer.setOrientation(LinearLayout.VERTICAL);
                // Project-tree indentation is physical left-to-right, independent of device locale.
                childContainer.setPadding(dp(20), 0, 0, 0);
                folderNode.addView(childContainer, new LinearLayout.LayoutParams(-1, -2));
                addTreeEntries(child, childContainer, depth + 1);
            }
        }
    }

    private void removeExpandedDirectoryAndDescendants(File directory) {
        String directoryKey = treePathKey(directory);
        String prefix = directoryKey + File.separator;
        java.util.Iterator<String> iterator = expandedDirectories.iterator();
        while (iterator.hasNext()) {
            String path = iterator.next();
            if (path.equals(directoryKey) || path.startsWith(prefix)) iterator.remove();
        }
    }

    private String fileIcon(File file) {
        String ext = extension(file);
        if ("java".equals(ext)) return "[JAVA]";
        if ("kt".equals(ext) || "kts".equals(ext)) return "[KT]";
        if ("xml".equals(ext)) return "[XML]";
        if ("json".equals(ext)) return "[JSON]";
        if ("txt".equals(ext) || "md".equals(ext)) return "[TXT]";
        if ("gradle".equals(ext)) return "[GRADLE]";
        return "[FILE]";
    }

    private void showFileActions(File target) {
        String[] options = {"New", "Rename", "Duplicate", "Copy (drag)", "Move (drag)",
            "Import", "Export", "Share", "Delete", "Copy path"};
        new android.app.AlertDialog.Builder(this).setTitle(target.getName())
            .setItems(options, (dialog, which) -> {
                switch (which) {
                    case 0: selectedTreeItem = target; showNewComponentDialog(target.isDirectory() ? target : target.getParentFile()); break;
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
            selectedTreeItem = dest;
            expandTreeAncestors(destination);
            Toast.makeText(this, pendingMove ? "Moved" : "Copied", Toast.LENGTH_SHORT).show();
            showDrawer();
        } catch (Exception e) {
            Toast.makeText(this, "Transfer failed: " + e.getMessage(), Toast.LENGTH_LONG).show();
        }
    }

    private void expandTreeAncestors(File directory) {
        File current = directory;
        while (current != null && !current.equals(projectRoot)) {
            if (current.isDirectory()) expandedDirectories.add(treePathKey(current));
            current = current.getParentFile();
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
                    selectedTreeItem = dest;
                    expandTreeAncestors(dest.getParentFile());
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
        try { copyRecursively(target,dest); selectedTreeItem = dest; expandTreeAncestors(dest.getParentFile()); showDrawer(); }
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
                    renderTabs(); if(activeFile()!=null) loadActiveFile(); else { codeEditor.setText(""); filenameLabel.setText("No file"); if (filePathLabel != null) filePathLabel.setText(""); }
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
                selectedTreeItem = dest; expandTreeAncestors(importTarget); showDrawer(); Toast.makeText(this,"Imported "+dest.getName(),Toast.LENGTH_SHORT).show();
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
        File requested = directory;
        if (requested != null && requested.isFile()) requested = requested.getParentFile();
        if (requested == null && selectedTreeItem != null) {
            requested = selectedTreeItem.isDirectory() ? selectedTreeItem : selectedTreeItem.getParentFile();
        }
        File resolved = requested != null && requested.isDirectory() ? requested : projectRoot;
        try {
            resolved = resolved.getCanonicalFile();
            ensureInsideProject(resolved);
        } catch (IOException e) {
            Toast.makeText(this, "Invalid destination folder.", Toast.LENGTH_LONG).show();
            return;
        }
        final File target = resolved;
        final String[] types = {"folder", "class", "interface", "enum", "generic class",
            "activity", "xml layout", "resource files", "kotlin", "txt", "json"};
        new android.app.AlertDialog.Builder(this).setTitle("New component in " + relativePath(target))
            .setItems(types, (d, which) -> {
                String type = types[which];
                if ("folder".equals(type)) promptFolderName(target);
                else if ("resource files".equals(type)) showResourceDialog(target);
                else if ("xml layout".equals(type)) promptComponent(target, "xml");
                else promptComponent(target, type);
            }).setNegativeButton("Cancel", null).show();
    }

    private String relativePath(File file) {
        try {
            String root = projectRoot.getCanonicalPath();
            String path = file.getCanonicalPath();
            return path.equals(root) ? "/" : path.substring(root.length()).replace(File.separatorChar, '/');
        } catch (Exception e) { return file.getName(); }
    }

    private void promptFolderName(File directory) {
        final File parentDirectory;
        try {
            parentDirectory = directory.getCanonicalFile();
            if (!parentDirectory.isDirectory()) throw new IOException("Destination is not a folder.");
            ensureInsideProject(parentDirectory);
        } catch (Exception e) {
            Toast.makeText(this, "Invalid folder destination.", Toast.LENGTH_LONG).show();
            return;
        }
        EditText name = new EditText(this);
        name.setSingleLine(true);
        name.setHint("Folder name");
        new android.app.AlertDialog.Builder(this).setTitle("New folder in " + relativePath(parentDirectory)).setView(name)
            .setNegativeButton("Cancel", null)
            .setPositiveButton("Create", (dialog, which) -> {
                String value = name.getText().toString().trim();
                if (value.isEmpty() || value.contains("/") || value.contains("\\") ||
                    value.equals(".") || value.equals("..")) {
                    Toast.makeText(this, "Enter a valid folder name.", Toast.LENGTH_LONG).show();
                    return;
                }
                File folder = new File(parentDirectory, value);
                try {
                    folder = folder.getCanonicalFile();
                    ensureInsideProject(folder);
                } catch (IOException e) {
                    Toast.makeText(this, "Invalid folder path.", Toast.LENGTH_LONG).show();
                    return;
                }
                if (folder.exists()) {
                    Toast.makeText(this, "A file or folder with this name already exists.", Toast.LENGTH_LONG).show();
                    return;
                }
                if (folder.mkdir()) {
                    // Expand the selected parent chain so the new folder is rendered
                    // as a direct child of the exact folder shown in the dialog path.
                    expandTreeAncestors(parentDirectory);
                    selectedTreeItem = folder;
                    Toast.makeText(this, "Folder created in " + relativePath(parentDirectory), Toast.LENGTH_SHORT).show();
                    showDrawer();
                } else Toast.makeText(this, "Could not create folder.", Toast.LENGTH_LONG).show();
            }).show();
    }

    private void promptComponent(File directory, String type) {
        LinearLayout form = new LinearLayout(this);
        form.setOrientation(LinearLayout.VERTICAL);
        form.setPadding(dp(18), dp(8), dp(18), dp(4));
        EditText name = new EditText(this);
        name.setSingleLine(true);
        name.setHint("xml".equals(type) ? "layout_name" : "ComponentName");
        form.addView(name);
        android.widget.Spinner access = new android.widget.Spinner(this);
        String[] accessValues = {"public", "protected", "private", "package-private"};
        access.setAdapter(new ArrayAdapter<String>(this, android.R.layout.simple_spinner_dropdown_item, accessValues));
        if ("xml".equals(type) || "txt".equals(type) || "json".equals(type) || "kotlin".equals(type))
            access.setVisibility(View.GONE);
        form.addView(access);
        android.widget.CheckBox main = new android.widget.CheckBox(this);
        main.setText("Create with main() method");
        main.setTextColor(Color.WHITE);
        main.setVisibility("class".equals(type) || "generic class".equals(type) ? View.VISIBLE : View.GONE);
        form.addView(main);
        android.widget.CheckBox onCreate = new android.widget.CheckBox(this);
        onCreate.setText("Activity includes onCreate()");
        onCreate.setTextColor(Color.WHITE);
        onCreate.setChecked(true);
        onCreate.setVisibility("activity".equals(type) ? View.VISIBLE : View.GONE);
        form.addView(onCreate);
        new android.app.AlertDialog.Builder(this).setTitle("Create " + type + " in " + relativePath(directory))
            .setView(form).setNegativeButton("Cancel", null)
            .setPositiveButton("Create", (d, w) -> createComponent(directory, type,
                name.getText().toString().trim(), accessValues[access.getSelectedItemPosition()],
                main.isChecked(), onCreate.isChecked())).show();
    }

    private void showResourceDialog(File selectedDirectory) {
        final String[] options = {
            "strings.xml — Text resources", "colors.xml — Colors",
            "dimens.xml — Dimensions", "styles.xml — Styles",
            "themes.xml — Themes", "arrays.xml — String / integer arrays",
            "integers.xml — Integer values", "bools.xml — Boolean values",
            "plurals.xml — Plural resources", "attrs.xml — Custom attributes",
            "ids.xml — ID resources", "fractions.xml — Fraction values",
            "drawable shape XML", "drawable selector XML", "drawable vector XML",
            "Audio file — Import to res/raw", "Video file — Import to res/raw",
            "Create all standard resource folders", "Create assets/documents and assets/demo"
        };
        new android.app.AlertDialog.Builder(this).setTitle("Android resources")
            .setItems(options, (dialog, which) -> {
                try {
                    File res = getMainResDirectory();
                    if (res == null) res = new File(projectRoot, "app/src/main/res");
                    if (!res.exists() && !res.mkdirs()) throw new IOException("Cannot create res folder.");

                    if (which == 15 || which == 16) {
                        File raw = new File(res, "raw");
                        if (!raw.exists() && !raw.mkdirs()) throw new IOException("Cannot create res/raw.");
                        chooseImportTarget(raw);
                        return;
                    }
                    if (which == 17) {
                        createStandardResourceFolders(res);
                        selectedTreeItem = res;
                        expandTreeAncestors(res);
                        Toast.makeText(this, "Standard Android resource folders created.", Toast.LENGTH_SHORT).show();
                        showDrawer();
                        return;
                    }
                    if (which == 18) {
                        File assets = new File(projectRoot, "app/src/main/assets");
                        File docs = new File(assets, "documents");
                        File demo = new File(assets, "demo");
                        if (!docs.exists() && !docs.mkdirs()) throw new IOException("Cannot create documents folder.");
                        if (!demo.exists() && !demo.mkdirs()) throw new IOException("Cannot create demo folder.");
                        selectedTreeItem = demo;
                        expandTreeAncestors(demo);
                        showDrawer();
                        Toast.makeText(this, "Created app/src/main/assets/documents and demo.", Toast.LENGTH_SHORT).show();
                        return;
                    }

                    String folder = which >= 12 && which <= 14 ? "drawable" : "values";
                    File destination = new File(res, folder);
                    if (!destination.exists() && !destination.mkdirs()) throw new IOException("Cannot create " + folder + ".");
                    String fileName;
                    String content;
                    switch (which) {
                        case 0:
                            fileName = "strings.xml";
                            content = "<?xml version=\"1.0\" encoding=\"utf-8\"?>\n<resources>\n    <string name=\"app_name\">My App</string>\n    <string name=\"hello_message\">Hello world</string>\n</resources>\n";
                            break;
                        case 1:
                            fileName = "colors.xml";
                            content = "<?xml version=\"1.0\" encoding=\"utf-8\"?>\n<resources>\n    <color name=\"color_primary\">#3F51B5</color>\n    <color name=\"color_primary_dark\">#303F9F</color>\n    <color name=\"color_accent\">#FF4081</color>\n</resources>\n";
                            break;
                        case 2:
                            fileName = "dimens.xml";
                            content = "<?xml version=\"1.0\" encoding=\"utf-8\"?>\n<resources>\n    <dimen name=\"spacing_small\">8dp</dimen>\n    <dimen name=\"spacing_medium\">16dp</dimen>\n    <dimen name=\"spacing_large\">24dp</dimen>\n    <dimen name=\"text_size_body\">16sp</dimen>\n</resources>\n";
                            break;
                        case 3:
                            fileName = "styles.xml";
                            content = "<?xml version=\"1.0\" encoding=\"utf-8\"?>\n<resources>\n    <style name=\"AppTheme\">\n        <item name=\"android:fontFamily\">sans</item>\n    </style>\n</resources>\n";
                            break;
                        case 4:
                            fileName = "themes.xml";
                            content = "<?xml version=\"1.0\" encoding=\"utf-8\"?>\n<resources>\n    <style name=\"Theme.MyApp\">\n        <item name=\"android:windowLightStatusBar\">true</item>\n    </style>\n</resources>\n";
                            break;
                        case 5:
                            fileName = "arrays.xml";
                            content = "<?xml version=\"1.0\" encoding=\"utf-8\"?>\n<resources>\n    <string-array name=\"example_items\">\n        <item>First</item>\n        <item>Second</item>\n    </string-array>\n    <integer-array name=\"example_numbers\">\n        <item>1</item>\n        <item>2</item>\n    </integer-array>\n</resources>\n";
                            break;
                        case 6:
                            fileName = "integers.xml";
                            content = "<?xml version=\"1.0\" encoding=\"utf-8\"?>\n<resources>\n    <integer name=\"animation_duration\">300</integer>\n</resources>\n";
                            break;
                        case 7:
                            fileName = "bools.xml";
                            content = "<?xml version=\"1.0\" encoding=\"utf-8\"?>\n<resources>\n    <bool name=\"is_feature_enabled\">true</bool>\n</resources>\n";
                            break;
                        case 8:
                            fileName = "plurals.xml";
                            content = "<?xml version=\"1.0\" encoding=\"utf-8\"?>\n<resources>\n    <plurals name=\"item_count\">\n        <item quantity=\"one\">%d item</item>\n        <item quantity=\"other\">%d items</item>\n    </plurals>\n</resources>\n";
                            break;
                        case 9:
                            fileName = "attrs.xml";
                            content = "<?xml version=\"1.0\" encoding=\"utf-8\"?>\n<resources>\n    <declare-styleable name=\"CustomView\">\n        <attr name=\"titleText\" format=\"string\" />\n        <attr name=\"titleColor\" format=\"color\" />\n    </declare-styleable>\n</resources>\n";
                            break;
                        case 10:
                            fileName = "ids.xml";
                            content = "<?xml version=\"1.0\" encoding=\"utf-8\"?>\n<resources>\n    <item name=\"view_title\" type=\"id\" />\n    <item name=\"view_action\" type=\"id\" />\n</resources>\n";
                            break;
                        case 11:
                            fileName = "fractions.xml";
                            content = "<?xml version=\"1.0\" encoding=\"utf-8\"?>\n<resources>\n    <fraction name=\"half\">50%</fraction>\n</resources>\n";
                            break;
                        case 12:
                            fileName = "background_shape.xml";
                            content = "<?xml version=\"1.0\" encoding=\"utf-8\"?>\n<shape xmlns:android=\"http://schemas.android.com/apk/res/android\" android:shape=\"rectangle\">\n    <corners android:radius=\"12dp\" />\n    <solid android:color=\"#3F51B5\" />\n</shape>\n";
                            break;
                        case 13:
                            fileName = "button_selector.xml";
                            content = "<?xml version=\"1.0\" encoding=\"utf-8\"?>\n<selector xmlns:android=\"http://schemas.android.com/apk/res/android\">\n    <item android:state_pressed=\"true\" android:drawable=\"@android:drawable/btn_default\" />\n    <item android:drawable=\"@android:drawable/btn_default\" />\n</selector>\n";
                            break;
                        default:
                            fileName = "ic_sample.xml";
                            content = "<?xml version=\"1.0\" encoding=\"utf-8\"?>\n<vector xmlns:android=\"http://schemas.android.com/apk/res/android\" android:width=\"24dp\" android:height=\"24dp\" android:viewportWidth=\"24\" android:viewportHeight=\"24\">\n    <path android:fillColor=\"#FF000000\" android:pathData=\"M12,2 L22,22 L2,22 Z\" />\n</vector>\n";
                            break;
                    }
                    File output = new File(destination, fileName);
                    if (output.exists()) throw new IOException(fileName + " already exists.");
                    writeTextFile(output, content);
                    selectedTreeItem = output;
                    expandTreeAncestors(destination);
                    openInTab(output);
                    showDrawer();
                    Toast.makeText(this, "Created " + relativePath(output), Toast.LENGTH_SHORT).show();
                } catch (Exception e) {
                    Toast.makeText(this, "Resource creation failed: " + e.getMessage(), Toast.LENGTH_LONG).show();
                }
            }).show();
    }

    private File getMainResDirectory() {
        File[] candidates = {
            new File(projectRoot, "app/src/main/res"),
            new File(projectRoot, "src/main/res")
        };
        for (File candidate : candidates) if (candidate.isDirectory()) return candidate;
        return null;
    }

    private void createStandardResourceFolders(File res) throws IOException {
        String[] folders = {
            "anim", "animator", "color", "drawable", "drawable-ldpi", "drawable-mdpi",
            "drawable-hdpi", "drawable-xhdpi", "drawable-xxhdpi", "drawable-xxxhdpi",
            "font", "layout", "layout-land", "layout-port", "menu",
            "mipmap-ldpi", "mipmap-mdpi", "mipmap-hdpi", "mipmap-xhdpi",
            "mipmap-xxhdpi", "mipmap-xxxhdpi", "navigation", "raw",
            "values", "values-land", "values-night", "values-v21", "xml"
        };
        for (String folder : folders) {
            File dir = new File(res, folder);
            if (!dir.exists() && !dir.mkdirs()) throw new IOException("Cannot create " + folder);
        }
    }

    private void writeTextFile(File file, String content) throws IOException {
        FileOutputStream out = new FileOutputStream(file);
        try { out.write(content.getBytes(StandardCharsets.UTF_8)); }
        finally { out.close(); }
    }

    private File findMainActivityDirectory() {
        File[] roots = {
            new File(projectRoot, "app/src/main/java"),
            new File(projectRoot, "app/src/main/kotlin"),
            new File(projectRoot, "src/main/java"),
            new File(projectRoot, "src/main/kotlin")
        };
        for (File root : roots) {
            File found = findNamedFile(root, "MainActivity.java");
            if (found == null) found = findNamedFile(root, "MainActivity.kt");
            if (found != null) return found.getParentFile();
        }
        return null;
    }

    private boolean isSourceComponent(String type) {
        return "class".equals(type) || "interface".equals(type) ||
            "enum".equals(type) || "generic class".equals(type) ||
            "activity".equals(type) || "kotlin".equals(type);
    }

    // When the Java/Kotlin source root itself is selected, create source files
    // beside MainActivity in the app's existing package directory.
    private File resolveSourceDirectory(File directory) {
        if (directory == null) return null;
        File selected = directory;
        if (selected.isFile()) selected = selected.getParentFile();
        if (selected == null) return null;
        File[] sourceRoots = {
            new File(projectRoot, "app/src/main/java"),
            new File(projectRoot, "app/src/main/kotlin"),
            new File(projectRoot, "src/main/java"),
            new File(projectRoot, "src/main/kotlin")
        };
        try {
            String selectedPath = selected.getCanonicalPath();
            for (File sourceRoot : sourceRoots) {
                if (sourceRoot.getCanonicalPath().equals(selectedPath)) {
                    File mainDirectory = findMainActivityDirectory();
                    if (mainDirectory != null && mainDirectory.isDirectory())
                        return mainDirectory.getCanonicalFile();
                    break;
                }
            }
            return selected.getCanonicalFile();
        } catch (IOException e) {
            return selected;
        }
    }

    private File findNamedFile(File directory, String name) {
        if (directory == null || !directory.isDirectory()) return null;
        File[] children = directory.listFiles();
        if (children == null) return null;
        for (File child : children) {
            if (child.isFile() && child.getName().equals(name)) return child;
            if (child.isDirectory()) {
                File found = findNamedFile(child, name);
                if (found != null) return found;
            }
        }
        return null;
    }

    private void createComponent(File directory, String type, String name, String access,
                                boolean withMain, boolean withOnCreate) {
        boolean sourceType = isSourceComponent(type);
        if (name.isEmpty() ||
            (sourceType && !name.matches("[A-Za-z_][A-Za-z0-9_]*")) ||
            (!sourceType && !name.matches("[A-Za-z0-9_.-]+"))) {
            Toast.makeText(this, "Enter a valid component name.", Toast.LENGTH_LONG).show();
            return;
        }

        boolean kotlin = "kotlin".equals(type);
        // Always respect the exact directory selected in the project tree.
        // The Java/Kotlin source root is a valid destination in its own right.
        File base = directory;
        if (base != null && base.isFile()) base = base.getParentFile();
        if (base == null && selectedTreeItem != null) {
            base = selectedTreeItem.isDirectory() ? selectedTreeItem : selectedTreeItem.getParentFile();
        }
        if ("xml".equals(type)) {
            base = getMainResDirectory();
            if (base == null) base = new File(projectRoot, "app/src/main/res");
            base = new File(base, "layout");
        }
        if (base == null) base = projectRoot;
        String pkg = packageForDirectory(base);
        try {
            String rootPath = projectRoot.getCanonicalPath();
            String basePath = base.getCanonicalPath();
            if (!basePath.equals(rootPath) && !basePath.startsWith(rootPath + File.separator))
                throw new IOException("Destination is outside the project.");
        } catch (Exception e) {
            Toast.makeText(this, "Invalid destination: " + e.getMessage(), Toast.LENGTH_LONG).show();
            return;
        }
        if (!base.exists() && !base.mkdirs()) {
            Toast.makeText(this, "Cannot create destination folder.", Toast.LENGTH_LONG).show();
            return;
        }
        String extension = "xml".equals(type) ? ".xml" : "txt".equals(type) ? ".txt" :
            "json".equals(type) ? ".json" : kotlin ? ".kt" : ".java";
        File dest = new File(base, name + extension);
        if (dest.exists()) {
            Toast.makeText(this, "Component already exists in " + relativePath(base) + ".", Toast.LENGTH_SHORT).show();
            return;
        }

        String typeModifier = "public".equals(access) ? "public " : "";
        String memberModifier = ("protected".equals(access) || "private".equals(access)) ? access + " " : "";
        String packageLine = pkg.isEmpty() ? "" : "package " + pkg + ";\n\n";
        String source;
        if ("xml".equals(type)) {
            source = "<?xml version=\"1.0\" encoding=\"utf-8\"?>\n<LinearLayout xmlns:android=\"http://schemas.android.com/apk/res/android\" android:layout_width=\"match_parent\" android:layout_height=\"match_parent\" android:orientation=\"vertical\">\n</LinearLayout>\n";
        } else if ("txt".equals(type)) {
            source = "";
        } else if ("json".equals(type)) {
            source = "{\n  \"name\": \"" + name + "\"\n}\n";
        } else if (kotlin) {
            source = (pkg.isEmpty() ? "" : "package " + pkg + "\n\n") +
                "class " + name + " {\n}\n";
        } else if ("interface".equals(type)) {
            source = packageLine + typeModifier + "interface " + name + " {\n}\n";
        } else if ("enum".equals(type)) {
            source = packageLine + typeModifier + "enum " + name + " {\n    ;\n" +
                ("private".equals(access) || "protected".equals(access) ? "    private " + name + "() { }\n" : "") +
                "}\n";
        } else if ("activity".equals(type)) {
            source = packageLine + typeModifier + "class " + name + " extends android.app.Activity {\n" +
                (memberModifier.isEmpty() ? "" : "    " + memberModifier + name + "() { }\n") +
                (withOnCreate ? "    @Override\n    protected void onCreate(android.os.Bundle savedInstanceState) {\n        super.onCreate(savedInstanceState);\n    }\n" : "") +
                "}\n";
        } else {
            source = packageLine + typeModifier + "class " + name + ("generic class".equals(type) ? "<T>" : "") + " {\n" +
                (memberModifier.isEmpty() ? "" : "    " + memberModifier + name + "() {\n    }\n") +
                (withMain ? "    public static void main(String[] args) {\n    }\n" : "") + "}\n";
        }
        try {
            writeTextFile(dest, source);
            selectedTreeItem = dest;
            expandTreeAncestors(base);
            openInTab(dest);
            showDrawer();
            Toast.makeText(this, "Created " + relativePath(dest), Toast.LENGTH_SHORT).show();
        } catch (Exception e) {
            Toast.makeText(this, "Create failed: " + e.getMessage(), Toast.LENGTH_LONG).show();
        }
    }

    private File findProjectFolder(String suffix) {
        File[] found=new File[1]; findFolder(projectRoot,suffix,found); return found[0];
    }
    private void findFolder(File dir,String suffix,File[] found) {
        if(found[0]!=null)return;
        if(dir.getPath().replace(File.separatorChar,'/').endsWith(suffix)){found[0]=dir;return;}
        File[] children=dir.listFiles(); if(children!=null)for(File f:children)if(f.isDirectory())findFolder(f,suffix,found);
    }
    private String packageForDirectory(File directory) {
        if (directory == null) return "";
        String[] sourceRoots = {
            "app/src/main/java", "app/src/main/kotlin",
            "src/main/java", "src/main/kotlin"
        };
        try {
            String target = directory.getCanonicalPath();
            String project = projectRoot.getCanonicalPath();
            for (String relativeRoot : sourceRoots) {
                File sourceRoot = new File(projectRoot, relativeRoot);
                String root = sourceRoot.getCanonicalPath();
                if (target.equals(root)) return "";
                if (target.startsWith(root + File.separator)) {
                    String packagePath = target.substring(root.length() + 1);
                    return packagePath.replace(File.separatorChar, '.');
                }
            }
        } catch (IOException ignored) { }
        // Files created outside a Java/Kotlin source root have no package declaration.
        return "";
    }

    private String readPackageFromProject() {
        File marker=new File(projectRoot,".ideplus-project");
        try { java.io.BufferedReader r=new java.io.BufferedReader(new java.io.FileReader(marker)); try {String line;while((line=r.readLine())!=null)if(line.startsWith("package="))return line.substring(8).trim();}finally{r.close();} } catch(Exception ignored){}
        return "com.example.app";
    }

    private void updateCompletionContext(Editable editable) {
        if (codeEditor == null || activeFile() == null || applyingCompletion) return;
        final int requestId = ++completionRequestId;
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
                if (requestId != completionRequestId || codeEditor == null) return;
                if (count > 0 && codeEditor.hasFocus()) codeEditor.showDropDown();
                else codeEditor.dismissDropDown();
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
        if (filePathLabel != null) filePathLabel.setText("PATH  " + relativePath(file));
        updateLineNumbers(codeEditor.getText());
        codeEditor.setSelection(codeEditor.length());
        highlight(codeEditor.getText());
    }

    private void applyEditorTextSize(float sizeSp) {
        editorTextSizeSp = Math.max(8f, Math.min(32f, sizeSp));
        if (codeEditor != null) {
            codeEditor.setTextSize(editorTextSizeSp);
            codeEditor.requestLayout();
        }
        if (lineNumbers != null) {
            lineNumbers.setTextSize(editorTextSizeSp);
            lineNumbers.requestLayout();
        }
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

    private boolean isEnterText(CharSequence text) {
        return text != null && (text.toString().equals("\n") ||
            text.toString().equals("\r") || text.toString().equals("\r\n"));
    }

    private void handleEditorEnter() {
        if (codeEditor == null) return;
        codeEditor.dismissDropDown();
        Editable editable = codeEditor.getText();
        int start = codeEditor.getSelectionStart();
        int end = codeEditor.getSelectionEnd();
        if (start < 0) start = editable.length();
        if (end < 0) end = start;
        int cursor = Math.min(start, end);
        int selectionEnd = Math.max(start, end);
        int lineStart = cursor;
        while (lineStart > 0 && editable.charAt(lineStart - 1) != '\n') lineStart--;
        int indentEnd = lineStart;
        while (indentEnd < editable.length()) {
            char ch = editable.charAt(indentEnd);
            if (ch == ' ' || ch == '\t') indentEnd++;
            else break;
        }
        String indent = editable.subSequence(lineStart, indentEnd).toString();
        boolean betweenPair = cursor == selectionEnd && cursor > 0 && cursor < editable.length() &&
            ((editable.charAt(cursor - 1) == '{' && editable.charAt(cursor) == '}') ||
             (editable.charAt(cursor - 1) == '(' && editable.charAt(cursor) == ')') ||
             (editable.charAt(cursor - 1) == '[' && editable.charAt(cursor) == ']'));
        String insertion;
        int newCursor;
        if (betweenPair) {
            insertion = "\n" + indent + "    " + "\n" + indent;
            newCursor = cursor + 1 + indent.length() + 4;
        } else {
            insertion = "\n" + indent;
            newCursor = cursor + insertion.length();
        }
        editable.replace(cursor, selectionEnd, insertion);
        codeEditor.setSelection(newCursor);
        saveCurrentBuffer();
    }

    private boolean deletePairedSymbol(boolean forward) {
        if (codeEditor == null) return false;
        Editable editable = codeEditor.getText();
        int start = codeEditor.getSelectionStart();
        int end = codeEditor.getSelectionEnd();
        if (start < 0 || end < 0) return false;
        if (start != end) return false;
        int cursor = start;
        String[] tokens = {"&&", "==", "!=", "=>", "->"};
        for (String token : tokens) {
            int tokenStart = forward ? cursor : cursor - token.length();
            if (tokenStart >= 0 && tokenStart + token.length() <= editable.length() &&
                editable.subSequence(tokenStart, tokenStart + token.length()).toString().equals(token)) {
                editable.delete(tokenStart, tokenStart + token.length());
                codeEditor.setSelection(tokenStart);
                saveCurrentBuffer();
                return true;
            }
        }
        if (cursor > 0 && cursor < editable.length()) {
            char left = editable.charAt(cursor - 1);
            char right = editable.charAt(cursor);
            boolean pair = (left == '(' && right == ')') || (left == '{' && right == '}') ||
                (left == '[' && right == ']') || (left == '"' && right == '"') ||
                (left == '\'' && right == '\'');
            if (pair) {
                editable.delete(cursor - 1, cursor + 1);
                codeEditor.setSelection(cursor - 1);
                saveCurrentBuffer();
                return true;
            }
        }
        return false;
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

    @Override
    public void onBackPressed() {
        new android.app.AlertDialog.Builder(this)
            .setTitle("Close Project")
            .setMessage("Do you want to close this project?")
            .setPositiveButton("OK", (dialog, which) -> finish())
            .setNegativeButton("Cancel", (dialog, which) -> dialog.dismiss())
            .show();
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
            refreshProjectTreeIfVisible();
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
