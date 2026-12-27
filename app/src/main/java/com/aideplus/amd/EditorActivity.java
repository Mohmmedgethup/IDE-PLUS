package com.aideplus.amd;

import android.app.Activity;
import android.os.Bundle;
import android.view.MenuItem;
import android.widget.EditText;
import android.widget.TextView;
import android.widget.Toast;

public class EditorActivity extends Activity {
    private EditText codeEditor;

    @Override
    protected void onCreate(Bundle savedInstanceState) {
        super.onCreate(savedInstanceState);
        setContentView(R.layout.activity_editor);

        codeEditor = findViewById(R.id.codeEditor);
        TextView saveButton = findViewById(R.id.saveButton);

        saveButton.setOnClickListener(v ->
            Toast.makeText(this, "Editor prototype: file saving will be added next.", Toast.LENGTH_SHORT).show()
        );
    }
}
