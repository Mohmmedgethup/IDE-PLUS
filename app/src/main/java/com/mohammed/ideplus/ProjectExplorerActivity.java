package com.mohammed.ideplus;

import android.app.Activity;
import android.content.Intent;
import android.graphics.Color;
import android.graphics.Typeface;
import android.graphics.drawable.GradientDrawable;
import android.os.Bundle;
import android.view.Gravity;
import android.view.View;
import android.widget.LinearLayout;
import android.widget.ScrollView;
import android.widget.TextView;
import android.widget.Toast;
import java.io.File;
import java.io.IOException;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.Comparator;

public class ProjectExplorerActivity extends Activity {
    private File projectsRoot;
    private LinearLayout projectList;
    private final int background = Color.rgb(11, 18, 32);
    private final int surface = Color.rgb(23, 35, 56);
    private final int white = Color.rgb(248, 250, 252);
    private final int muted = Color.rgb(148, 163, 184);
    private final int blue = Color.rgb(59, 130, 246);

    @Override protected void onCreate(Bundle state) {
        super.onCreate(state);
        projectsRoot = getExternalFilesDir("IDE_PLUS/Projects");
        if (projectsRoot == null) projectsRoot = new File(getFilesDir(), "IDE_PLUS/Projects");
        showProjects();
    }

    private void showProjects() {
        ScrollView scroll = new ScrollView(this);
        scroll.setFillViewport(true);
        scroll.setBackgroundColor(background);

        LinearLayout page = new LinearLayout(this);
        page.setOrientation(LinearLayout.VERTICAL);
        page.setPadding(dp(20), dp(22), dp(20), dp(24));
        scroll.addView(page);

        LinearLayout topBar = new LinearLayout(this);
        topBar.setOrientation(LinearLayout.HORIZONTAL);
        topBar.setGravity(Gravity.CENTER_VERTICAL);
        TextView back = text("‹", 30, white, true);
        back.setGravity(Gravity.CENTER);
        back.setBackground(round(surface, dp(24)));
        page.addView(topBar, params(-1, dp(48)));
        topBar.addView(back, params(dp(46), dp(46)));
        back.setOnClickListener(v -> finish());
        TextView brand = text("IDE PLUS", 14, blue, true);
        LinearLayout.LayoutParams brandParams = params(-2, -2);
        brandParams.leftMargin = dp(12);
        topBar.addView(brand, brandParams);

        TextView heading = text("My Project", 26, white, true);
        LinearLayout.LayoutParams hp = params(-1, -2);
        hp.topMargin = dp(22);
        page.addView(heading, hp);

        TextView subtitle = text("Choose a project to open its main source files in the editor.", 13, muted, false);
        LinearLayout.LayoutParams sp = params(-1, -2);
        sp.topMargin = dp(6);
        page.addView(subtitle, sp);

        projectList = new LinearLayout(this);
        projectList.setOrientation(LinearLayout.VERTICAL);
        LinearLayout.LayoutParams listParams = params(-1, -2);
        listParams.topMargin = dp(22);
        page.addView(projectList, listParams);

        File[] projects = projectsRoot.exists() ? projectsRoot.listFiles() : null;
        if (projects == null || projects.length == 0) {
            addMessage("No projects found. Create a project first.");
        } else {
            Arrays.sort(projects, Comparator.comparing(File::getName, String.CASE_INSENSITIVE_ORDER));
            int count = 0;
            for (File project : projects) {
                if (project.isDirectory() && new File(project, ".ideplus-project").isFile()) {
                    addProject(project);
                    count++;
                }
            }
            if (count == 0) addMessage("No IDE PLUS projects found. Create a project first.");
        }
        setContentView(scroll);
    }

    private void addProject(File project) {
        LinearLayout card = new LinearLayout(this);
        card.setOrientation(LinearLayout.VERTICAL);
        card.setPadding(dp(16), dp(15), dp(16), dp(15));
        card.setBackground(round(surface, dp(12)));

        TextView name = text("📁  " + project.getName(), 16, white, true);
        card.addView(name);
        TextView detail = text("Android project  •  Open main files", 12, muted, false);
        LinearLayout.LayoutParams detailParams = params(-1, -2);
        detailParams.topMargin = dp(5);
        card.addView(detail, detailParams);

        LinearLayout.LayoutParams cp = params(-1, -2);
        cp.bottomMargin = dp(10);
        projectList.addView(card, cp);
        card.setOnClickListener(v -> openProject(project));
    }

    private void openProject(File project) {
        try {
            File canonicalProject = project.getCanonicalFile();
            File main = findMainActivity(canonicalProject);
            if (main == null) {
                Toast.makeText(this, "MainActivity.java / MainActivity.kt was not found in this project.", Toast.LENGTH_LONG).show();
                return;
            }

            ArrayList<String> initialFiles = new ArrayList<>();
            initialFiles.add(main.getCanonicalPath());

            File sourceRoot = main.getParentFile();
            File kotlinExample = findNamedFile(sourceRoot, "KotlinExample.kt");
            if (kotlinExample == null) {
                kotlinExample = findNamedFile(new File(canonicalProject, "app/src/main/kotlin"), "KotlinExample.kt");
            }
            if (kotlinExample != null && kotlinExample.isFile() && !initialFiles.contains(kotlinExample.getCanonicalPath())) {
                initialFiles.add(kotlinExample.getCanonicalPath());
            }

            File layout = new File(canonicalProject, "app/src/main/res/layout/activity_main.xml");
            if (!layout.isFile()) layout = new File(canonicalProject, "src/main/res/layout/activity_main.xml");
            if (layout.isFile()) initialFiles.add(layout.getCanonicalPath());

            Intent editor = new Intent(this, EditorActivity.class);
            editor.putExtra(EditorActivity.EXTRA_FILE_PATH, main.getCanonicalPath());
            editor.putExtra(EditorActivity.EXTRA_PROJECT_ROOT, canonicalProject.getCanonicalPath());
            editor.putExtra(EditorActivity.EXTRA_INITIAL_FILES, initialFiles.toArray(new String[0]));
            startActivity(editor);
            finish();
        } catch (IOException e) {
            Toast.makeText(this, "Cannot open project: " + e.getMessage(), Toast.LENGTH_LONG).show();
        }
    }

    private File findMainActivity(File project) {
        String[] roots = {
            "app/src/main/java", "app/src/main/kotlin",
            "src/main/java", "src/main/kotlin"
        };
        for (String root : roots) {
            File source = new File(project, root);
            File javaMain = findNamedFile(source, "MainActivity.java");
            if (javaMain != null) return javaMain;
            File kotlinMain = findNamedFile(source, "MainActivity.kt");
            if (kotlinMain != null) return kotlinMain;
        }
        return null;
    }

    private File findNamedFile(File directory, String wantedName) {
        if (directory == null || !directory.isDirectory()) return null;
        File[] files = directory.listFiles();
        if (files == null) return null;
        Arrays.sort(files, Comparator.comparing(File::getName, String.CASE_INSENSITIVE_ORDER));
        for (File file : files) {
            if (file.isFile() && file.getName().equals(wantedName)) return file;
        }
        for (File file : files) {
            if (file.isDirectory() && !file.getName().equals("build")) {
                File found = findNamedFile(file, wantedName);
                if (found != null) return found;
            }
        }
        return null;
    }

    private void addMessage(String message) {
        TextView empty = text(message, 14, muted, false);
        empty.setPadding(dp(4), dp(12), dp(4), dp(12));
        projectList.addView(empty);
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
        d.setStroke(dp(1), Color.rgb(38, 54, 79));
        return d;
    }

    private LinearLayout.LayoutParams params(int width, int height) {
        return new LinearLayout.LayoutParams(width, height);
    }

    private int dp(int value) {
        return (int) (value * getResources().getDisplayMetrics().density + 0.5f);
    }
}
