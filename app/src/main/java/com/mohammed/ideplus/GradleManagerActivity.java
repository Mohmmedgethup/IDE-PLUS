package com.mohammed.ideplus;

import android.app.Activity;
import android.graphics.Color;
import android.graphics.Typeface;
import android.graphics.drawable.GradientDrawable;
import android.os.Bundle;
import android.view.View;
import android.widget.ArrayAdapter;
import android.widget.Button;
import android.widget.LinearLayout;
import android.widget.ScrollView;
import android.widget.Spinner;
import android.widget.TextView;
import android.widget.Toast;
import java.io.BufferedReader;
import java.io.File;
import java.io.FileInputStream;
import java.io.FileOutputStream;
import java.io.InputStreamReader;
import java.nio.charset.StandardCharsets;
import java.util.Arrays;
import java.util.Comparator;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

public class GradleManagerActivity extends Activity {
    private final int background = Color.rgb(11, 18, 32);
    private final int surface = Color.rgb(23, 35, 56);
    private final int white = Color.rgb(248, 250, 252);
    private final int muted = Color.rgb(148, 163, 184);
    private final int blue = Color.rgb(59, 130, 246);
    // Supported Gradle choices for the currently implemented AGP 7.4.x profile.
    private static final String[] GRADLE_VERSIONS = {"7.5.1", "7.6.4"};
    private File projectsRoot;
    private LinearLayout content;
    private File selectedProject;
    private Spinner versionSpinner;

    @Override protected void onCreate(Bundle state) {
        super.onCreate(state);
        projectsRoot = getExternalFilesDir("IDE_PLUS/Projects");
        if (projectsRoot == null) projectsRoot = new File(getFilesDir(), "IDE_PLUS/Projects");
        showProjects();
    }

    private void showProjects() {
        selectedProject = null;
        buildScreen("Gradle Manager", "Manage the Gradle Wrapper version separately for each project.");
        addInfo("SUPPORTED PROFILE", "Android Gradle Plugin 7.4.x • Gradle 7.5.1 or 7.6.4 • JDK 11");
        File[] projects = projectsRoot.exists() ? projectsRoot.listFiles() : null;
        if (projects == null || projects.length == 0) {
            addMessage("No IDE PLUS projects found. Create a project first.");
            return;
        }
        Arrays.sort(projects, Comparator.comparing(File::getName, String.CASE_INSENSITIVE_ORDER));
        for (File project : projects) {
            if (!project.isDirectory() || !new File(project, ".ideplus-project").isFile()) continue;
            String agp = detectAgp(project);
            String gradle = detectGradle(project);
            addItem(project.getName(),
                "AGP " + (agp == null ? "not detected" : agp) + "   •   Gradle " + (gradle == null ? "not configured" : gradle),
                () -> showProject(project));
        }
    }

    private void showProject(File project) {
        try {
            selectedProject = project.getCanonicalFile();
            String root = projectsRoot.getCanonicalPath() + File.separator;
            if (!selectedProject.getPath().startsWith(root) ||
                !new File(selectedProject, ".ideplus-project").isFile()) {
                selectedProject = null;
                showProjects();
                return;
            }
        } catch (Exception e) {
            selectedProject = null;
            showProjects();
            return;
        }

        String agp = detectAgp(selectedProject);
        String gradle = detectGradle(selectedProject);
        buildScreen(selectedProject.getName(), "Project-specific Gradle configuration");
        addInfo("ANDROID GRADLE PLUGIN", agp == null ? "Could not detect AGP version. No changes can be applied safely." : agp);
        addInfo("CURRENT GRADLE", gradle == null ? "No Gradle Wrapper version configured." : gradle);

        if (agp != null && agp.startsWith("7.4")) {
            addInfo("COMPATIBILITY", "For AGP 7.4.x, choose Gradle 7.5.1 (recommended) or 7.6.4. Use JDK 11.");
            TextView label = text("SELECT GRADLE VERSION", 11, muted, true);
            LinearLayout.LayoutParams lp = params(-1, -2);
            lp.topMargin = dp(5);
            lp.bottomMargin = dp(7);
            content.addView(label, lp);

            versionSpinner = new Spinner(this);
            String[] choices = {"7.5.1 — Recommended", "7.6.4 — Newer 7.x"};
            ArrayAdapter<String> adapter = new ArrayAdapter<String>(this,
                android.R.layout.simple_spinner_item, choices);
            adapter.setDropDownViewResource(android.R.layout.simple_spinner_dropdown_item);
            versionSpinner.setAdapter(adapter);
            int selected = "7.6.4".equals(gradle) ? 1 : 0;
            versionSpinner.setSelection(selected);
            versionSpinner.setPadding(dp(10), dp(4), dp(10), dp(4));
            versionSpinner.setBackground(round(surface, dp(10)));
            LinearLayout.LayoutParams vp = params(-1, dp(52));
            vp.bottomMargin = dp(12);
            content.addView(versionSpinner, vp);

            Button apply = makeButton("Apply selected Gradle version", blue);
            content.addView(apply, params(-1, dp(52)));
            apply.setOnClickListener(v -> applySelectedVersion());
        } else {
            addInfo("COMPATIBILITY CHECK",
                "This project is outside the currently supported AGP 7.4.x profile. The manager will not change its files. Broader AGP/JDK support will be added later.");
        }

        Button back = makeButton("Back to projects", surface);
        LinearLayout.LayoutParams bp = params(-1, dp(50));
        bp.topMargin = dp(12);
        content.addView(back, bp);
        back.setOnClickListener(v -> showProjects());
    }

    private void applySelectedVersion() {
        if (selectedProject == null || versionSpinner == null) return;
        String agp = detectAgp(selectedProject);
        if (agp == null || !agp.startsWith("7.4")) {
            Toast.makeText(this, "Unsupported AGP version. No changes made.", Toast.LENGTH_LONG).show();
            return;
        }
        String selected = versionSpinner.getSelectedItemPosition() == 1 ? GRADLE_VERSIONS[1] : GRADLE_VERSIONS[0];
        try {
            String rootPath = projectsRoot.getCanonicalPath() + File.separator;
            File project = selectedProject.getCanonicalFile();
            if (!project.getPath().startsWith(rootPath) ||
                !new File(project, ".ideplus-project").isFile()) {
                Toast.makeText(this, "Invalid project path. No changes made.", Toast.LENGTH_LONG).show();
                return;
            }
            File wrapperDir = new File(project, "gradle/wrapper");
            if (!wrapperDir.exists() && !wrapperDir.mkdirs()) throw new Exception("Cannot create gradle/wrapper");
            File properties = new File(wrapperDir, "gradle-wrapper.properties");
            String config =
                "distributionBase=GRADLE_USER_HOME\n" +
                "distributionPath=wrapper/dists\n" +
                "distributionUrl=https\\://services.gradle.org/distributions/gradle-" + selected + "-bin.zip\n" +
                "networkTimeout=10000\n" +
                "validateDistributionUrl=true\n" +
                "zipStoreBase=GRADLE_USER_HOME\n" +
                "zipStorePath=wrapper/dists\n";
            FileOutputStream out = new FileOutputStream(properties);
            try { out.write(config.getBytes(StandardCharsets.UTF_8)); }
            finally { out.close(); }
            Toast.makeText(this, "Gradle " + selected + " configured for " + project.getName(), Toast.LENGTH_LONG).show();
            showProject(project);
        } catch (Exception e) {
            Toast.makeText(this, "Could not configure Gradle: " + e.getMessage(), Toast.LENGTH_LONG).show();
        }
    }

    private String detectAgp(File project) {
        String[] paths = {"build.gradle", "build.gradle.kts", "gradle/libs.versions.toml", "app/build.gradle", "app/build.gradle.kts"};
        for (String path : paths) {
            String source = read(new File(project, path));
            if (source == null) continue;
            Matcher plugin = Pattern.compile("id\\s*['\\\"]com\\.android\\.application['\\\"]\\s*version\\s*['\\\"]([0-9]+\\.[0-9]+(?:\\.[0-9]+)?)['\\\"]").matcher(source);
            if (plugin.find()) return plugin.group(1);
            Matcher coordinate = Pattern.compile("com\\.android\\.tools\\.build:gradle:([0-9]+\\.[0-9]+(?:\\.[0-9]+)?)").matcher(source);
            if (coordinate.find()) return coordinate.group(1);
            Matcher alias = Pattern.compile("agp\\s*=\\s*['\\\"]([0-9]+\\.[0-9]+(?:\\.[0-9]+)?)['\\\"]").matcher(source);
            if (alias.find()) return alias.group(1);
        }
        return null;
    }

    private String detectGradle(File project) {
        String source = read(new File(project, "gradle/wrapper/gradle-wrapper.properties"));
        if (source == null) return null;
        Matcher matcher = Pattern.compile("distributionUrl=.*gradle-([0-9]+\\.[0-9]+(?:\\.[0-9]+)?)-(?:bin|all)\\.zip").matcher(source);
        return matcher.find() ? matcher.group(1) : null;
    }

    private String read(File file) {
        if (!file.isFile()) return null;
        StringBuilder value = new StringBuilder();
        try {
            BufferedReader reader = new BufferedReader(new InputStreamReader(new FileInputStream(file), StandardCharsets.UTF_8));
            try {
                String line;
                while ((line = reader.readLine()) != null) value.append(line).append('\n');
            } finally { reader.close(); }
            return value.toString();
        } catch (Exception ignored) { return null; }
    }

    private void buildScreen(String title, String subtitle) {
        ScrollView scroll = new ScrollView(this);
        scroll.setFillViewport(true);
        scroll.setBackgroundColor(background);
        LinearLayout page = new LinearLayout(this);
        page.setOrientation(LinearLayout.VERTICAL);
        page.setPadding(dp(20), dp(22), dp(20), dp(26));
        scroll.addView(page);
        LinearLayout topBar = new LinearLayout(this);
        topBar.setOrientation(LinearLayout.HORIZONTAL);
        topBar.setGravity(android.view.Gravity.CENTER_VERTICAL);
        TextView back = text("‹", 30, white, true);
        back.setGravity(android.view.Gravity.CENTER);
        back.setBackground(round(surface, dp(24)));
        page.addView(topBar, params(-1, dp(48)));
        topBar.addView(back, params(dp(46), dp(46)));
        back.setOnClickListener(v -> finish());
        TextView brand = text("IDE PLUS", 14, blue, true);
        LinearLayout.LayoutParams brandParams = params(-2, -2);
        brandParams.leftMargin = dp(12);
        topBar.addView(brand, brandParams);
        TextView heading = text(title, 25, white, true);
        LinearLayout.LayoutParams hp = params(-1, -2);
        hp.topMargin = dp(24);
        page.addView(heading, hp);
        TextView sub = text(subtitle, 13, muted, false);
        LinearLayout.LayoutParams sp = params(-1, -2);
        sp.topMargin = dp(5);
        page.addView(sub, sp);
        content = new LinearLayout(this);
        content.setOrientation(LinearLayout.VERTICAL);
        LinearLayout.LayoutParams cp = params(-1, -2);
        cp.topMargin = dp(22);
        page.addView(content, cp);
        setContentView(scroll);
    }

    private void addInfo(String heading, String detail) {
        LinearLayout card = new LinearLayout(this);
        card.setOrientation(LinearLayout.VERTICAL);
        card.setPadding(dp(15), dp(13), dp(15), dp(13));
        card.setBackground(round(surface, dp(12)));
        card.addView(text(heading, 11, blue, true));
        TextView body = text(detail, 14, white, false);
        LinearLayout.LayoutParams bp = params(-1, -2);
        bp.topMargin = dp(7);
        card.addView(body, bp);
        LinearLayout.LayoutParams cp = params(-1, -2);
        cp.bottomMargin = dp(10);
        content.addView(card, cp);
    }

    private void addItem(String title, String detail, Runnable action) {
        LinearLayout card = new LinearLayout(this);
        card.setOrientation(LinearLayout.VERTICAL);
        card.setPadding(dp(15), dp(14), dp(15), dp(14));
        card.setBackground(round(surface, dp(12)));
        card.addView(text(title, 16, white, true));
        TextView sub = text(detail, 12, muted, false);
        LinearLayout.LayoutParams sp = params(-1, -2);
        sp.topMargin = dp(5);
        card.addView(sub, sp);
        LinearLayout.LayoutParams cp = params(-1, -2);
        cp.bottomMargin = dp(9);
        content.addView(card, cp);
        card.setOnClickListener(v -> action.run());
    }

    private void addMessage(String value) { content.addView(text(value, 14, muted, false)); }

    private Button makeButton(String label, int color) {
        Button button = new Button(this);
        button.setText(label);
        button.setAllCaps(false);
        button.setTextColor(Color.WHITE);
        button.setBackgroundTintList(android.content.res.ColorStateList.valueOf(color));
        return button;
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

    private LinearLayout.LayoutParams params(int width, int height) { return new LinearLayout.LayoutParams(width, height); }
    private int dp(int value) { return (int) (value * getResources().getDisplayMetrics().density + 0.5f); }
}
