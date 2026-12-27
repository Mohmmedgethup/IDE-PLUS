package com.example.myfirst;

import android.app.Activity;
import android.os.Bundle;
import android.widget.TextView;

public class MainActivity extends Activity {
    @Override
    protected void onCreate(Bundle savedInstanceState) {
        super.onCreate(savedInstanceState);
        TextView message = new TextView(this);
        message.setText("Hello from MyFirst");
        message.setTextSize(22);
        message.setPadding(32, 48, 32, 32);
        setContentView(message);
    }
}
