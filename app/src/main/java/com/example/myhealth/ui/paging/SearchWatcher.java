package com.example.myhealth.ui.paging;

import android.os.Handler;
import android.text.*;

public final class SearchWatcher implements TextWatcher {
    private final Handler handler;
    private final Runnable search;
    public SearchWatcher(Handler handler, Runnable search) {
        this.handler = handler;
        this.search = search;
    }
    @Override
    public void beforeTextChanged(CharSequence s, int start, int count, int after) {}
    @Override
    public void onTextChanged(CharSequence s, int start, int before, int count) {
        handler.removeCallbacks(search);
        handler.postDelayed(search, 300);
    }
    @Override
    public void afterTextChanged(Editable text) {}
}
