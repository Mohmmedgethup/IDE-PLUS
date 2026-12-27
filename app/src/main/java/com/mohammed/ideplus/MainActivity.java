package com.mohammed.ideplus;

import android.app.Activity;
import android.content.Intent;
import android.os.Bundle;
import android.view.View;
import android.widget.Button;
import android.widget.TextView;

public class MainActivity extends Activity {
    @Override
    protected void onCreate(Bundle savedInstanceState) {
        super.onCreate(savedInstanceState);
        setContentView(R.layout.activity_main);

        Button newProjectButton = findViewById(R.id.newProjectButton);
        Button openEditorButton = findViewById(R.id.openEditorButton);
        TextView versionText = findViewById(R.id.versionText);

        versionText.setText("IDE PLUS  •  Version 1.0");

        View.OnClickListener openEditor = new View.OnClickListener() {
            @Override
            public void onClick(View view) {
                Intent intent = new Intent(MainActivity.this, EditorActivity.class);
                startActivity(intent);
            }
        };

        newProjectButton.setOnClickListener(openEditor);
        openEditorButton.setOnClickListener(openEditor);
    }
}
