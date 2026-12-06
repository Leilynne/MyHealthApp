package com.example.myhealth.ui.notification;

import android.os.Bundle;
import android.widget.EditText;
import android.widget.TextView;
import androidx.annotation.Nullable;
import androidx.appcompat.app.AppCompatActivity;
import com.example.myhealth.R;

public class LsDetailActivity extends AppCompatActivity {
    @Override
    protected void onCreate(@Nullable Bundle savedInstanceState) {
        super.onCreate(savedInstanceState);
        setContentView(R.layout.card_ls);

        findViewById(R.id.saveLs).setVisibility(android.view.View.GONE);

        TextView nameLs = findViewById(R.id.nameLs);
        EditText description = findViewById(R.id.viewDiscriptionLs);

        nameLs.setText(getIntent().getStringExtra("medicine_name"));
        description.setText(getIntent().getStringExtra("medicine_description"));
    }
}
