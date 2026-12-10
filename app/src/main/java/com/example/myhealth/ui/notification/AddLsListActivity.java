package com.example.myhealth.ui.notification;

import android.os.Bundle;
import androidx.appcompat.app.AppCompatActivity;
import androidx.recyclerview.widget.*;
import com.example.myhealth.R;
import com.example.myhealth.ui.paging.*;
import java.util.*;

public class AddLsListActivity extends AppCompatActivity {
    private PagedCollection<Medicine> pages;
    private final android.os.Handler handler =
            new android.os.Handler(android.os.Looper.getMainLooper());
    @Override
    protected void onCreate(Bundle state) {
        super.onCreate(state);
        setContentView(R.layout.add_ls_diary);
        RecyclerView list = findViewById(R.id.rvLs);
        list.setLayoutManager(new LinearLayoutManager(this));
        List<Medicine> rows = new ArrayList<>();
        LsAdapter adapter = new LsAdapter(this, rows, getIntent().getStringExtra("time_of_day"));
        list.setAdapter(adapter);
        PagingBar bar = PagingBar.below(list);
        pages = new PagedCollection<>("medicine", Medicine.class, result -> {
            bar.render(result);
            rows.clear();
            rows.addAll(result.rows);
            adapter.notifyDataSetChanged();
            list.scrollToPosition(0);
        });
        bar.bind(pages);
        android.widget.EditText search = findViewById(R.id.etSearchLs);
        search.addTextChangedListener(new com.example.myhealth.ui.paging.SearchWatcher(
                handler, () -> pages.search(search.getText().toString())));
        pages.search("");
    }
    @Override
    protected void onDestroy() {
        handler.removeCallbacksAndMessages(null);
        pages.cancel();
        super.onDestroy();
    }
}
