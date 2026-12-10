package com.example.myhealth.ui.paging;

import android.content.Intent;
import android.os.Bundle;
import android.view.*;
import android.widget.*;
import androidx.appcompat.app.AppCompatActivity;
import com.example.myhealth.R;
import java.util.*;

/** Paged reference-data selection; only the chosen item returns to the form. */
public class OptionPickerActivity extends AppCompatActivity {
    public static class Option {
        public int id;
        public String name;
    }
    private PagedCollection<Option> pages;
    @Override
    protected void onCreate(Bundle state) {
        super.onCreate(state);
        String collection = getIntent().getStringExtra("collection");
        if (!"brand".equals(collection) && !"category".equals(collection)) {
            finish();
            return;
        }
        setTitle("brand".equals(collection) ? R.string.food_brand_label
                                              : R.string.food_category_label);
        LinearLayout root = new LinearLayout(this);
        root.setOrientation(LinearLayout.VERTICAL);
        root.setFitsSystemWindows(true);
        int padding = getResources().getDimensionPixelSize(R.dimen.screen_padding);
        root.setPadding(padding, padding, padding, padding);
        ListView list = new ListView(this);
        root.addView(list, new LinearLayout.LayoutParams(-1, 0, 1));
        PagingBar bar = new PagingBar(this, null);
        root.addView(bar, new LinearLayout.LayoutParams(-1, -2));
        setContentView(root);
        List<Option> rows = new ArrayList<>();
        ArrayAdapter<String> adapter =
                new ArrayAdapter<>(this, android.R.layout.simple_list_item_1, new ArrayList<>());
        list.setAdapter(adapter);
        pages = new PagedCollection<>(collection, Option.class, result -> {
            bar.render(result);
            rows.clear();
            rows.addAll(result.rows);
            adapter.clear();
            for (Option option : rows) adapter.add(option.name);
            adapter.notifyDataSetChanged();
            list.setSelection(0);
        });
        bar.bind(pages);
        list.setOnItemClickListener((parent, view, position, id) -> {
            Option option = rows.get(position);
            setResult(RESULT_OK,
                    new Intent().putExtra("id", option.id).putExtra("name", option.name));
            finish();
        });
        pages.reset(Collections.emptyMap());
    }
    @Override
    protected void onDestroy() {
        if (pages != null)
            pages.cancel();
        super.onDestroy();
    }
}
