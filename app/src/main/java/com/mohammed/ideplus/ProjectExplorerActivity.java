package com.mohammed.ideplus;

import android.app.Activity;
import android.app.AlertDialog;
import android.content.Intent;
import android.graphics.Color;
import android.graphics.Typeface;
import android.graphics.drawable.GradientDrawable;
import android.os.Bundle;
import android.view.View;
import android.widget.LinearLayout;
import android.widget.Button;
import android.widget.EditText;
import android.widget.ScrollView;
import android.widget.TextView;
import android.widget.Toast;
import java.io.File;
import java.util.Arrays;
import java.util.Comparator;

public class ProjectExplorerActivity extends Activity {
    public static final String EXTRA_PROJECT_PATH = "com.mohammed.ideplus.PROJECT_PATH";
    private LinearLayout list;
    private TextView pathLabel;
    private File projectsRoot;
    private File currentProject;
    private File currentDirectory;
    private final int background = Color.rgb(11, 18, 32);
    private final int surface = Color.rgb(23, 35, 56);
    private final int white = Color.rgb(248, 250, 252);
    private final int muted = Color.rgb(148, 163, 184);
    private final int blue = Color.rgb(59, 130, 246);

    @Override protected void onCreate(Bundle state) {
        super.onCreate(state);
        projectsRoot = getExternalFilesDir("IDE_PLUS/Projects");
        if (projectsRoot == null) projectsRoot = new File(getFilesDir(), "IDE_PLUS/Projects");
        String requestedPath = getIntent().getStringExtra(EXTRA_PROJECT_PATH);
        if (requestedPath != null) {
            try {
                File requestedProject = new File(requestedPath).getCanonicalFile();
                String rootPath = projectsRoot.getCanonicalPath() + File.separator;
                if (requestedProject.getPath().startsWith(rootPath) &&
                    requestedProject.isDirectory() &&
                    new File(requestedProject, ".ideplus-project").isFile()) {
                    openProject(requestedProject);
                    return;
                }
            } catch (Exception ignored) { }
        }
        showProjects();
    }

    private void showProjects() {
        currentProject = null;
        currentDirectory = null;
        buildScreen("My Projects", "Select a project to browse its files.");
        File[] projects = projectsRoot.exists() ? projectsRoot.listFiles() : null;
        if (projects == null || projects.length == 0) {
            addMessage("No projects found. Create a project first.");
            return;
        }
        Arrays.sort(projects, Comparator.comparing(File::getName, String.CASE_INSENSITIVE_ORDER));
        for (File project : projects) {
            if (project.isDirectory() && new File(project, ".ideplus-project").isFile()) {
                addItem("▣  " + project.getName(), "Android project", () -> openProject(project));
            }
        }
    }

    private void openProject(File project) {
        currentProject = project;
        currentDirectory = project;
        showDirectory();
    }

    private void showDirectory() {
        buildScreen(currentProject.getName(), relativePath());
        File[] files = currentDirectory.listFiles();
        if (files == null) {
            addMessage("This folder cannot be opened.");
            return;
        }
        Arrays.sort(files, (a, b) -> {
            if (a.isDirectory() != b.isDirectory()) return a.isDirectory() ? -1 : 1;
            return a.getName().compareToIgnoreCase(b.getName());
        });
        if (!currentDirectory.equals(currentProject)) {
            addItem("⬆  ..", "Go to parent folder", () -> {
                currentDirectory = currentDirectory.getParentFile();
                showDirectory();
            });
        }
        if (files.length == 0) addMessage("This folder is empty.");
        for (File file : files) {
            if (file.isDirectory()) {
                addItem("📁  " + file.getName(), "Folder", () -> {
                    currentDirectory = file;
                    showDirectory();
                });
            } else {
                addItem("‹/›  " + file.getName(), formatSize(file.length()), () -> openFile(file));
            }
        }
    }

    private void promptCreateFile(String type) {
        EditText nameInput = new EditText(this);
        nameInput.setSingleLine(true);
        nameInput.setHint(type.equals("XML") ? "layout_name" : "ClassName");
        nameInput.setTextColor(white);
        nameInput.setHintTextColor(muted);
        nameInput.setPadding(dp(14), dp(8), dp(14), dp(8));
        String extension = type.equals("Java") ? ".java" : type.equals("Kotlin") ? ".kt" : ".xml";
        new AlertDialog.Builder(this)
            .setTitle("Create " + type + " file")
            .setMessage("File will be created in: " + relativePath())
            .setView(nameInput)
            .setNegativeButton("Cancel", null)
            .setPositiveButton("Create", (dialog, which) -> createFile(type, nameInput.getText().toString().trim(), extension))
            .show();
    }

    private void createFile(String type, String name, String extension) {
        if (name.isEmpty() || !name.matches("[A-Za-z_][A-Za-z0-9_]*")) {
            Toast.makeText(this, "Use a valid file name without extension.", Toast.LENGTH_LONG).show();
            return;
        }
        File target = new File(currentDirectory, name + extension);
        if (target.exists()) {
            Toast.makeText(this, "This file already exists.", Toast.LENGTH_SHORT).show();
            return;
        }
        String source;
        if (type.equals("XML")) {
            source = "<?xml version=\\"1.0\\" encoding=\\"utf-8\\"?>\\n<LinearLayout xmlns:android=\\"http://schemas.android.com/apk/res/android\\" android:layout_width=\\"match_parent\\" android:layout_height=\\"match_parent\\" android:orientation=\\"vertical\\">\\n    <TextView android:layout_width=\\"wrap_content\\" android:layout_height=\\"wrap_content\\" android:text=\\"Hello XML\\" />\\n</LinearLayout>\\n";
        } else {
            String pkg = readPackageName();
            if (type.equals("Java")) {
                source = "package " + pkg + ";\\n\\npublic class " + name + " {\\n    // TODO: Implement your class\\n}\\n";
            } else {
                source = "package " + pkg + "\\n\\nclass " + name + " {\\n    // TODO: Implement your class\\n}\\n";
            }
        }
        try {
            java.io.FileOutputStream out = new java.io.FileOutputStream(target);
            try { out.write(source.getBytes(java.nio.charset.StandardCharsets.UTF_8)); }
            finally { out.close(); }
            Toast.makeText(this, type + " file created.", Toast.LENGTH_SHORT).show();
            showDirectory();
            openFile(target);
        } catch (Exception e) {
            Toast.makeText(this, "Could not create file: " + e.getMessage(), Toast.LENGTH_LONG).show();
        }
    }

    private String readPackageName() {
        File marker = new File(currentProject, ".ideplus-project");
        try {
            java.io.BufferedReader reader = new java.io.BufferedReader(new java.io.FileReader(marker));
            try {
                String line;
                while ((line = reader.readLine()) != null) {
                    if (line.startsWith("package=")) return line.substring(8).trim();
                }
            } finally { reader.close(); }
        } catch (Exception ignored) { }
        return "com.example.app";
    }

    private void openFile(File file) {
        try {
            String root = currentProject.getCanonicalPath() + File.separator;
            if (!file.getCanonicalPath().startsWith(root)) {
                Toast.makeText(this, "File is outside this project.", Toast.LENGTH_SHORT).show();
                return;
            }
            Intent intent = new Intent(this, EditorActivity.class);
            intent.putExtra(EditorActivity.EXTRA_FILE_PATH, file.getCanonicalPath());
            intent.putExtra(EditorActivity.EXTRA_PROJECT_ROOT, currentProject.getCanonicalPath());
            startActivity(intent);
        } catch (Exception e) {
            Toast.makeText(this, "Cannot open file: " + e.getMessage(), Toast.LENGTH_LONG).show();
        }
    }

    private void buildScreen(String title, String subtitle) {
        ScrollView scroll = new ScrollView(this);
        scroll.setFillViewport(true);
        scroll.setBackgroundColor(background);
        LinearLayout page = new LinearLayout(this);
        page.setOrientation(LinearLayout.VERTICAL);
        page.setPadding(dp(20), dp(22), dp(20), dp(24));
        scroll.addView(page);
        TextView back = text("‹  IDE PLUS", 15, blue, true);
        page.addView(back);
        back.setOnClickListener(v -> {
            if (currentProject == null) finish();
            else showProjects();
        });
        TextView heading = text(title, 25, white, true);
        LinearLayout.LayoutParams hp = params(-1, -2);
        hp.topMargin = dp(24);
        page.addView(heading, hp);
        pathLabel = text(subtitle, 12, muted, false);
        LinearLayout.LayoutParams pp = params(-1, -2);
        pp.topMargin = dp(5);
        page.addView(pathLabel, pp);
        if (currentProject != null) {
            LinearLayout createRow = new LinearLayout(this);
            createRow.setOrientation(LinearLayout.HORIZONTAL);
            String[] types = {"Java", "Kotlin", "XML"};
            for (String type : types) {
                Button button = new Button(this);
                button.setText("+ " + type);
                button.setAllCaps(false);
                button.setTextSize(12);
                button.setTextColor(white);
                button.setBackgroundTintList(android.content.res.ColorStateList.valueOf(blue));
                LinearLayout.LayoutParams bp = new LinearLayout.LayoutParams(0, dp(44), 1);
                bp.setMargins(dp(2), dp(12), dp(2), dp(4));
                createRow.addView(button, bp);
                button.setOnClickListener(v -> promptCreateFile(type));
            }
            page.addView(createRow);
        }
        list = new LinearLayout(this);
        list.setOrientation(LinearLayout.VERTICAL);
        LinearLayout.LayoutParams lp = params(-1, -2);
        lp.topMargin = dp(22);
        page.addView(list, lp);
        setContentView(scroll);
    }

    private void addItem(String title, String detail, Runnable action) {
        LinearLayout row = new LinearLayout(this);
        row.setOrientation(LinearLayout.VERTICAL);
        row.setPadding(dp(15), dp(13), dp(15), dp(13));
        row.setBackground(round(surface, dp(12)));
        TextView name = text(title, 15, white, true);
        row.addView(name);
        TextView info = text(detail, 12, muted, false);
        LinearLayout.LayoutParams ip = params(-1, -2);
        ip.topMargin = dp(4);
        row.addView(info, ip);
        LinearLayout.LayoutParams rp = params(-1, -2);
        rp.bottomMargin = dp(9);
        list.addView(row, rp);
        row.setOnClickListener(v -> action.run());
    }

    private void addMessage(String message) {
        TextView empty = text(message, 14, muted, false);
        empty.setPadding(dp(4), dp(12), dp(4), dp(12));
        list.addView(empty);
    }

    private String relativePath() {
        String path = currentDirectory.getAbsolutePath().substring(currentProject.getAbsolutePath().length());
        return path.length() == 0 ? "Project root" : path.replace(File.separator, " / ").replaceFirst("^ / ", "");
    }

    private String formatSize(long bytes) {
        if (bytes < 1024) return bytes + " B";
        if (bytes < 1024 * 1024) return (bytes / 1024) + " KB";
        return (bytes / (1024 * 1024)) + " MB";
    }

    private TextView text(String value, int size, int color, boolean bold) {
        TextView view = new TextView(this);
        view.setText(value);
        view.setTextSize(size);
        view.setTextColor(color);
        if (bold) view.setTypeface(Typeface.DEFAULT, Typeface.BOLD);
        return view;
    }

    private GradientDrawable round(int color, int radius) {
        GradientDrawable d = new GradientDrawable();
        d.setColor(color);
        d.setCornerRadius(radius);
        return d;
    }

    private LinearLayout.LayoutParams params(int width, int height) {
        return new LinearLayout.LayoutParams(width, height);
    }

    private int dp(int value) {
        return (int) (value * getResources().getDisplayMetrics().density + 0.5f);
    }
}
