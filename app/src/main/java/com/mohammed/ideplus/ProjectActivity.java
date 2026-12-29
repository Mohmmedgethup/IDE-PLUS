package com.mohammed.ideplus;

import android.app.Activity;
import android.content.Intent;
import android.os.Bundle;
import android.view.Gravity;
import android.view.View;
import android.widget.ArrayAdapter;
import android.widget.Button;
import android.widget.EditText;
import android.widget.LinearLayout;
import android.widget.ScrollView;
import android.widget.Spinner;
import android.widget.TextView;
import android.widget.Toast;
import android.graphics.Color;
import android.graphics.Typeface;
import android.graphics.drawable.GradientDrawable;
import java.io.File;
import java.io.FileOutputStream;
import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.util.regex.Pattern;

public class ProjectActivity extends Activity {
    private EditText projectNameInput;
    private EditText packageInput;
    private Spinner languageSpinner;
    private Spinner minSdkSpinner;
    private Spinner maxSdkSpinner;

    @Override
    protected void onCreate(Bundle state) {
        super.onCreate(state);
        setContentView(createScreen());
    }

    private View createScreen() {
        int bg = Color.rgb(11, 18, 32);
        int white = Color.rgb(248, 250, 252);
        int muted = Color.rgb(148, 163, 184);
        int blue = Color.rgb(59, 130, 246);

        ScrollView scroll = new ScrollView(this);
        scroll.setFillViewport(true);
        scroll.setBackgroundColor(bg);
        LinearLayout page = new LinearLayout(this);
        page.setOrientation(LinearLayout.VERTICAL);
        page.setPadding(dp(22), dp(24), dp(22), dp(28));
        scroll.addView(page);

        LinearLayout topBar = new LinearLayout(this);
        topBar.setOrientation(LinearLayout.HORIZONTAL);
        topBar.setGravity(Gravity.CENTER_VERTICAL);
        TextView back = label("‹", 30, white, true);
        back.setGravity(Gravity.CENTER);
        back.setBackground(round(Color.rgb(23, 35, 56), dp(24)));
        page.addView(topBar, params(-1, dp(48)));
        topBar.addView(back, params(dp(46), dp(46)));
        back.setOnClickListener(v -> finish());
        TextView topLabel = label("IDE PLUS", 14, blue, true);
        LinearLayout.LayoutParams topLabelParams = params(-2, -2);
        topLabelParams.leftMargin = dp(12);
        topBar.addView(topLabel, topLabelParams);

        TextView title = label("Create new project", 26, white, true);
        LinearLayout.LayoutParams titleParams = params(-1, -2);
        titleParams.topMargin = dp(28);
        page.addView(title, titleParams);
        TextView subtitle = label("Set up an Android application workspace.", 14, muted, false);
        page.addView(subtitle);

        addFieldLabel(page, "PROJECT NAME", muted);
        projectNameInput = new EditText(this);
        projectNameInput.setSingleLine(true);
        projectNameInput.setText("MyFirstApp");
        projectNameInput.setTextColor(white);
        projectNameInput.setHintTextColor(muted);
        projectNameInput.setHint("Example: MyFirstApp");
        projectNameInput.setBackground(round(Color.rgb(23, 35, 56), dp(10)));
        projectNameInput.setPadding(dp(14), dp(12), dp(14), dp(12));
        addInput(page, projectNameInput);

        addFieldLabel(page, "PACKAGE NAME", muted);
        packageInput = new EditText(this);
        packageInput.setSingleLine(true);
        packageInput.setText("com.example.myfirstapp");
        packageInput.setTextColor(white);
        packageInput.setHintTextColor(muted);
        packageInput.setHint("com.example.myapp");
        packageInput.setBackground(round(Color.rgb(23, 35, 56), dp(10)));
        packageInput.setPadding(dp(14), dp(12), dp(14), dp(12));
        addInput(page, packageInput);

        addFieldLabel(page, "PROGRAMMING LANGUAGE", muted);
        languageSpinner = new Spinner(this);
        String[] languages = {"Java", "Kotlin"};
        ArrayAdapter<String> adapter = new ArrayAdapter<String>(this, android.R.layout.simple_spinner_item, languages);
        adapter.setDropDownViewResource(android.R.layout.simple_spinner_dropdown_item);
        languageSpinner.setAdapter(adapter);
        languageSpinner.setPadding(dp(12), dp(4), dp(12), dp(4));
        languageSpinner.setBackground(round(Color.rgb(23, 35, 56), dp(10)));
        page.addView(languageSpinner, params(-1, dp(52)));

        addFieldLabel(page, "MINIMUM ANDROID SDK", muted);
        minSdkSpinner = new Spinner(this);
        String[] minSdkValues = {"API 21 - Android 5.0", "API 23 - Android 6.0",
            "API 24 - Android 7.0", "API 26 - Android 8.0", "API 28 - Android 9.0",
            "API 29 - Android 10", "API 30 - Android 11", "API 31 - Android 12",
            "API 33 - Android 13"};
        ArrayAdapter<String> minAdapter = new ArrayAdapter<String>(this,
            android.R.layout.simple_spinner_item, minSdkValues);
        minAdapter.setDropDownViewResource(android.R.layout.simple_spinner_dropdown_item);
        minSdkSpinner.setAdapter(minAdapter);
        minSdkSpinner.setSelection(0);
        minSdkSpinner.setPadding(dp(12), dp(4), dp(12), dp(4));
        minSdkSpinner.setBackground(round(Color.rgb(23, 35, 56), dp(10)));
        page.addView(minSdkSpinner, params(-1, dp(52)));

        addFieldLabel(page, "MAXIMUM ANDROID SDK", muted);
        maxSdkSpinner = new Spinner(this);
        String[] maxSdkValues = {"No maximum", "API 28 - Android 9.0",
            "API 29 - Android 10", "API 30 - Android 11", "API 31 - Android 12",
            "API 33 - Android 13"};
        ArrayAdapter<String> maxAdapter = new ArrayAdapter<String>(this,
            android.R.layout.simple_spinner_item, maxSdkValues);
        maxAdapter.setDropDownViewResource(android.R.layout.simple_spinner_dropdown_item);
        maxSdkSpinner.setAdapter(maxAdapter);
        maxSdkSpinner.setSelection(0);
        maxSdkSpinner.setPadding(dp(12), dp(4), dp(12), dp(4));
        maxSdkSpinner.setBackground(round(Color.rgb(23, 35, 56), dp(10)));
        page.addView(maxSdkSpinner, params(-1, dp(52)));

        TextView info = label("The project will be created in IDE PLUS/Projects inside this app's storage. You can access it from the project manager.", 13, muted, false);
        LinearLayout.LayoutParams infoParams = params(-1, -2);
        infoParams.topMargin = dp(18);
        page.addView(info, infoParams);

        Button create = new Button(this);
        create.setText("Create project");
        create.setTextColor(Color.WHITE);
        create.setTextSize(16);
        create.setAllCaps(false);
        create.setBackgroundTintList(android.content.res.ColorStateList.valueOf(blue));
        LinearLayout.LayoutParams createParams = params(-1, dp(54));
        createParams.topMargin = dp(26);
        page.addView(create, createParams);
        create.setOnClickListener(v -> createProject());
        return scroll;
    }

    private void createProject() {
        String name = projectNameInput.getText().toString().trim();
        String packageName = packageInput.getText().toString().trim();
        String language = String.valueOf(languageSpinner.getSelectedItem());
        int minSdk = new int[]{21,23,24,26,28,29,30,31,33}[minSdkSpinner.getSelectedItemPosition()];
        int maxSdk = new int[]{0,28,29,30,31,33}[maxSdkSpinner.getSelectedItemPosition()];

        if (maxSdk != 0 && minSdk > maxSdk) {
            Toast.makeText(this, "Maximum SDK must be equal to or higher than Minimum SDK.", Toast.LENGTH_LONG).show();
            return;
        }

        if (!Pattern.matches("[A-Za-z][A-Za-z0-9_-]{1,39}", name)) {
            projectNameInput.setError("Use 2-40 letters, numbers, _ or -; start with a letter.");
            return;
        }
        if (!Pattern.matches("[A-Za-z_][A-Za-z0-9_]*(\\.[A-Za-z_][A-Za-z0-9_]*)+", packageName)) {
            packageInput.setError("Enter a valid package, e.g. com.example.myapp");
            return;
        }

        File root = getExternalFilesDir("IDE_PLUS/Projects");
        if (root == null) root = new File(getFilesDir(), "IDE_PLUS/Projects");
        File project = new File(root, name);
        if (project.exists()) {
            projectNameInput.setError("A project with this name already exists.");
            return;
        }

        try {
            createStructure(project, packageName, language, minSdk, maxSdk);
            Toast.makeText(this, "Project created successfully", Toast.LENGTH_SHORT).show();
            String packagePath = packageName.replace('.', File.separatorChar);
            File mainSource = new File(project, "app/src/main/" +
                (language.equals("Kotlin") ? "kotlin/" + packagePath + "/MainActivity.kt"
                    : "java/" + packagePath + "/MainActivity.java"));
            File kotlinExample = new File(project, "app/src/main/kotlin/" + packagePath + "/KotlinExample.kt");
            File mainLayout = new File(project, "app/src/main/res/layout/activity_main.xml");
            java.util.ArrayList<String> initialFiles = new java.util.ArrayList<>();
            if (mainSource.isFile()) initialFiles.add(mainSource.getCanonicalPath());
            if (kotlinExample.isFile()) initialFiles.add(kotlinExample.getCanonicalPath());
            if (mainLayout.isFile()) initialFiles.add(mainLayout.getCanonicalPath());
            if (initialFiles.isEmpty()) throw new IOException("Main project source files were not generated.");
            Intent editor = new Intent(this, EditorActivity.class);
            editor.putExtra(EditorActivity.EXTRA_FILE_PATH, initialFiles.get(0));
            editor.putExtra(EditorActivity.EXTRA_PROJECT_ROOT, project.getCanonicalPath());
            editor.putExtra(EditorActivity.EXTRA_INITIAL_FILES, initialFiles.toArray(new String[0]));
            startActivity(editor);
            finish();
        } catch (IOException e) {
            deleteTree(project);
            Toast.makeText(this, "Could not create project: " + e.getMessage(), Toast.LENGTH_LONG).show();
        }
    }

    private void createStructure(File root, String packageName, String language, int minSdk, int maxSdk) throws IOException {
        String packagePath = packageName.replace('.', '/');
        File javaDir = new File(root, "app/src/main/" + (language.equals("Kotlin") ? "kotlin/" : "java/") + packagePath);
        File resDir = new File(root, "app/src/main/res/layout");
        mkdir(new File(root, "gradle/wrapper"));
        mkdir(javaDir);
        copyAsset("gradle-wrapper.jar", new File(root, "gradle/wrapper/gradle-wrapper.jar"));
        copyAsset("gradlew", new File(root, "gradlew"));
        copyAsset("gradlew.bat", new File(root, "gradlew.bat"));
        new File(root, "gradlew").setExecutable(true, false);
        write(root, "gradle/wrapper/gradle-wrapper.properties",
            "distributionBase=GRADLE_USER_HOME\n" +
            "distributionPath=wrapper/dists\n" +
            "distributionUrl=https\\://services.gradle.org/distributions/gradle-7.5.1-bin.zip\n" +
            "networkTimeout=10000\n" +
            "zipStoreBase=GRADLE_USER_HOME\n" +
            "zipStorePath=wrapper/dists\n");
        mkdir(resDir);
        File resourceRoot = new File(root, "app/src/main/res");
        String[] resourceFolders = {
            "anim", "animator", "color", "drawable", "drawable-ldpi", "drawable-mdpi",
            "drawable-hdpi", "drawable-xhdpi", "drawable-xxhdpi", "drawable-xxxhdpi",
            "font", "layout-land", "menu", "mipmap-ldpi", "mipmap-mdpi", "mipmap-hdpi",
            "mipmap-xhdpi", "mipmap-xxhdpi", "mipmap-xxxhdpi", "navigation", "raw",
            "values", "values-land", "values-night", "xml"
        };
        String[] additionalResourceFolders = {
            "drawable-nodpi", "drawable-anydpi", "mipmap-anydpi", "mipmap-anydpi-v26",
            "values-v21", "values-v23", "values-v24", "values-v26", "values-v28"
        };
        for (String folder : resourceFolders) mkdir(new File(resourceRoot, folder));
        for (String folder : additionalResourceFolders) mkdir(new File(resourceRoot, folder));
        write(root, "app/src/main/res/values/strings.xml",
            "<?xml version=\"1.0\" encoding=\"utf-8\"?>\n<resources>\n    <string name=\"app_name\">" + root.getName() + "</string>\n    <string name=\"hello_message\">Hello world</string>\n</resources>\n");
        write(root, "app/src/main/res/values/colors.xml",
            "<?xml version=\"1.0\" encoding=\"utf-8\"?>\n<resources>\n    <color name=\"color_primary\">#3F51B5</color>\n    <color name=\"color_primary_dark\">#303F9F</color>\n    <color name=\"color_accent\">#FF4081</color>\n</resources>\n");
        write(root, "app/src/main/res/values/dimens.xml",
            "<?xml version=\"1.0\" encoding=\"utf-8\"?>\n<resources>\n    <dimen name=\"spacing_small\">8dp</dimen>\n    <dimen name=\"spacing_medium\">16dp</dimen>\n    <dimen name=\"spacing_large\">24dp</dimen>\n</resources>\n");
        write(root, "app/src/main/res/values/styles.xml",
            "<?xml version=\"1.0\" encoding=\"utf-8\"?>\n<resources>\n    <style name=\"AppTheme\" parent=\"android:style/Theme.Material.Light.NoActionBar\" />\n</resources>\n");
        write(root, "app/src/main/res/values/arrays.xml",
            "<?xml version=\"1.0\" encoding=\"utf-8\"?>\n<resources>\n    <string-array name=\"example_items\"><item>First</item><item>Second</item></string-array>\n</resources>\n");
        write(root, "app/src/main/res/values/integers.xml",
            "<?xml version=\"1.0\" encoding=\"utf-8\"?>\n<resources>\n    <integer name=\"animation_duration\">300</integer>\n</resources>\n");
        write(root, "app/src/main/res/values/bools.xml",
            "<?xml version=\"1.0\" encoding=\"utf-8\"?>\n<resources>\n    <bool name=\"is_feature_enabled\">true</bool>\n</resources>\n");
        write(root, "app/src/main/res/values/plurals.xml",
            "<?xml version=\"1.0\" encoding=\"utf-8\"?>\n<resources>\n    <plurals name=\"item_count\"><item quantity=\"one\">%d item</item><item quantity=\"other\">%d items</item></plurals>\n</resources>\n");
        write(root, "app/src/main/res/values/themes.xml",
            "<?xml version=\"1.0\" encoding=\"utf-8\"?>\n<resources>\n    <style name=\"Theme.MyApp\" parent=\"android:style/Theme.Material.Light.NoActionBar\" />\n</resources>\n");
        write(root, "app/src/main/res/values/attrs.xml",
            "<?xml version=\"1.0\" encoding=\"utf-8\"?>\n<resources>\n    <declare-styleable name=\"CustomView\"><attr name=\"titleText\" format=\"string\" /></declare-styleable>\n</resources>\n");
        write(root, "app/src/main/res/values/ids.xml",
            "<?xml version=\"1.0\" encoding=\"utf-8\"?>\n<resources>\n    <item name=\"view_title\" type=\"id\" />\n</resources>\n");
        write(root, "app/src/main/res/values/fractions.xml",
            "<?xml version=\"1.0\" encoding=\"utf-8\"?>\n<resources>\n    <fraction name=\"half\">50%</fraction>\n</resources>\n");
        File assets = new File(root, "app/src/main/assets");
        mkdir(new File(assets, "documents"));
        mkdir(new File(assets, "demo"));

        write(root, "settings.gradle", "pluginManagement { repositories { google(); mavenCentral(); gradlePluginPortal() } }\n" +
            "dependencyResolutionManagement { repositoriesMode.set(RepositoriesMode.FAIL_ON_PROJECT_REPOS); repositories { google(); mavenCentral() } }\n" +
            "rootProject.name = \"" + root.getName() + "\"\ninclude ':app'\n");

        String rootGradle;
        String appPlugins;
        rootGradle = "plugins { id 'com.android.application' version '7.4.2' apply false; id 'org.jetbrains.kotlin.android' version '1.8.22' apply false }\n";
        appPlugins = "plugins { id 'com.android.application'; id 'org.jetbrains.kotlin.android' }\n";
        write(root, "build.gradle", rootGradle);
        write(root, "gradle.properties", "org.gradle.jvmargs=-Xmx2048m -Dfile.encoding=UTF-8\nandroid.useAndroidX=true\n");
        String appGradle = appPlugins + "\nandroid {\n    namespace '" + packageName + "'\n    compileSdk 33\n" +
            "    defaultConfig { applicationId '" + packageName + "'; minSdk " + minSdk + "; targetSdk 28; versionCode 1; versionName '1.0' }\n" +
            "    compileOptions { sourceCompatibility JavaVersion.VERSION_1_8; targetCompatibility JavaVersion.VERSION_1_8 }\n" +
            "    kotlinOptions { jvmTarget = '1.8' }\n}\n";
        write(root, "app/build.gradle", appGradle);
        write(root, "app/src/main/AndroidManifest.xml",
            "<?xml version=\"1.0\" encoding=\"utf-8\"?>\n<manifest xmlns:android=\"http://schemas.android.com/apk/res/android\">" +
            (maxSdk == 0 ? "" : "<uses-sdk android:maxSdkVersion=\"" + maxSdk + "\"/>") +
            "<application android:theme=\"@android:style/Theme.Material.Light.NoActionBar\" android:label=\"" + root.getName() +
            "\"><activity android:name=\".MainActivity\" android:exported=\"true\"><intent-filter><action android:name=\"android.intent.action.MAIN\"/><category android:name=\"android.intent.category.LAUNCHER\"/></intent-filter></activity></application></manifest>\n");
        write(root, "app/src/main/res/layout/activity_main.xml",
            "<?xml version=\"1.0\" encoding=\"utf-8\"?>\n<LinearLayout xmlns:android=\"http://schemas.android.com/apk/res/android\" android:layout_width=\"match_parent\" android:layout_height=\"match_parent\" android:gravity=\"center\" android:orientation=\"vertical\" android:padding=\"24dp\"><TextView android:id=\"@+id/messageText\" android:layout_width=\"wrap_content\" android:layout_height=\"wrap_content\" android:text=\"Hello from " + root.getName() + "\" android:textSize=\"22sp\" /></LinearLayout>\n");

        if (language.equals("Kotlin")) {
            String source = "package " + packageName + "\n\nimport android.app.Activity\nimport android.os.Bundle\n\nclass MainActivity : Activity() {\n    override fun onCreate(savedInstanceState: Bundle?) {\n        super.onCreate(savedInstanceState)\n        setContentView(R.layout.activity_main)\n    }\n}\n";
            write(root, "app/src/main/kotlin/" + packagePath + "/MainActivity.kt", source);
        } else {
            String source = "package " + packageName + ";\n\nimport android.app.Activity;\nimport android.os.Bundle;\n\npublic class MainActivity extends Activity {\n    @Override\n    protected void onCreate(Bundle savedInstanceState) {\n        super.onCreate(savedInstanceState);\n        setContentView(R.layout.activity_main);\n    }\n}\n";
            write(root, "app/src/main/java/" + packagePath + "/MainActivity.java", source);
        }
        String kotlinSample = "package " + packageName + "\n\n/** Kotlin example for this hybrid workspace. */\nclass KotlinExample {\n    fun greeting(name: String): String = \"Hello, $name\"\n}\n";
        write(root, "app/src/main/kotlin/" + packagePath + "/KotlinExample.kt", kotlinSample);
        write(root, "README.md", "# " + root.getName() + "\n\nAndroid application project created with IDE PLUS.\n\nLanguage: " + language + "\nPackage: " + packageName + "\n\nOpen this folder in a compatible Android Gradle environment.\n");
        write(root, ".ideplus-project", "name=" + root.getName() + "\nlanguage=" + language + "\npackage=" + packageName + "\n");
    }

    private void copyAsset(String assetName, File destination) throws IOException {
        java.io.InputStream input = getAssets().open(assetName);
        FileOutputStream output = new FileOutputStream(destination);
        try {
            byte[] buffer = new byte[8192];
            int count;
            while ((count = input.read(buffer)) != -1) output.write(buffer, 0, count);
        } finally {
            try { input.close(); } finally { output.close(); }
        }
    }

    private void mkdir(File dir) throws IOException {
        if (!dir.exists() && !dir.mkdirs()) throw new IOException("Cannot create " + dir.getPath());
    }

    private void write(File root, String relative, String content) throws IOException {
        File file = new File(root, relative);
        File parent = file.getParentFile();
        if (parent != null) mkdir(parent);
        FileOutputStream out = new FileOutputStream(file);
        try { out.write(content.getBytes(StandardCharsets.UTF_8)); } finally { out.close(); }
    }

    private void deleteTree(File file) {
        if (file == null || !file.exists()) return;
        if (file.isDirectory()) {
            File[] children = file.listFiles();
            if (children != null) for (File child : children) deleteTree(child);
        }
        file.delete();
    }

    private void addFieldLabel(LinearLayout page, String text, int color) {
        TextView label = label(text, 11, color, true);
        LinearLayout.LayoutParams p = params(-1, -2);
        p.topMargin = dp(22);
        p.bottomMargin = dp(7);
        page.addView(label, p);
    }

    private void addInput(LinearLayout page, EditText input) {
        input.setPadding(dp(14), dp(4), dp(14), dp(4));
        input.setTextSize(15);
        input.setBackground(round(Color.rgb(23, 35, 56), dp(10)));
        page.addView(input, params(-1, dp(52)));
    }

    private TextView label(String text, int size, int color, boolean bold) {
        TextView view = new TextView(this);
        view.setText(text);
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
