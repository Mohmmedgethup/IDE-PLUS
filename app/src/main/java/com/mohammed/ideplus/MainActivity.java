package com.mohammed.ideplus;

import android.app.Activity;
import android.content.Intent;
import android.os.Bundle;
import android.widget.Button;
import android.widget.TextView;
import java.io.File;

public class MainActivity extends Activity {
    private TextView workspaceStatus;

    @Override protected void onCreate(Bundle savedInstanceState) {
        super.onCreate(savedInstanceState);
        setContentView(R.layout.activity_main);
        Button newProjectButton = findViewById(R.id.newProjectButton);
        Button openEditorButton = findViewById(R.id.openEditorButton);
        Button gradleManagerButton = findViewById(R.id.gradleManagerButton);
        Button buildManagerButton = findViewById(R.id.buildManagerButton);
        TextView versionText = findViewById(R.id.versionText);
        workspaceStatus = findViewById(R.id.workspaceStatus);
        versionText.setText("IDE PLUS  •  Version 1.3");
        newProjectButton.setOnClickListener(v ->
            startActivity(new Intent(MainActivity.this, ProjectActivity.class)));
        openEditorButton.setText("Open Project Explorer");
        openEditorButton.setOnClickListener(v ->
            startActivity(new Intent(MainActivity.this, ProjectExplorerActivity.class)));
        gradleManagerButton.setOnClickListener(v ->
            startActivity(new Intent(MainActivity.this, GradleManagerActivity.class)));
        buildManagerButton.setOnClickListener(v ->
            startActivity(new Intent(MainActivity.this, BuildManagerActivity.class)));
    }

    @Override protected void onResume() {
        super.onResume();
        if (workspaceStatus == null) return;
        File root = getExternalFilesDir("IDE_PLUS/Projects");
        if (root == null) root = new File(getFilesDir(), "IDE_PLUS/Projects");
        File[] projects = root.exists() ? root.listFiles() : null;
        int count = 0;
        if (projects != null) for (File file : projects) {
            if (file.isDirectory() && new File(file, ".ideplus-project").exists()) count++;
        }
        workspaceStatus.setText(count == 0
            ? "No projects yet. Create your first project to begin coding with IDE PLUS."
            : count + (count == 1 ? " project created. Your workspace is ready." : " projects created. Your workspace is ready."));
    }
}
