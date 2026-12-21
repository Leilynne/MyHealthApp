package com.example.myhealth.ui.paging;

import android.content.Context;
import android.util.AttributeSet;
import android.view.ViewGroup;
import android.widget.LinearLayout;
import androidx.recyclerview.widget.RecyclerView;
import com.example.myhealth.R;

public final class PagingBar extends LinearLayout {
    private final android.widget.TextView pageStatus;
    private final android.widget.Button pagePrevious, pageNext, pageRetry;
    public PagingBar(Context context, AttributeSet attrs) {
        super(context, attrs);
        setOrientation(VERTICAL);
        android.view.LayoutInflater.from(context).inflate(R.layout.view_paging, this);
        pageStatus = findViewById(R.id.pageStatus);
        pagePrevious = findViewById(R.id.pagePrevious);
        pageNext = findViewById(R.id.pageNext);
        pageRetry = findViewById(R.id.pageRetry);
    }
    public static PagingBar below(RecyclerView list) {
        LinearLayout parent = (LinearLayout) list.getParent();
        PagingBar bar = new PagingBar(list.getContext(), null);
        parent.addView(bar, parent.indexOfChild(list) + 1,
                new LinearLayout.LayoutParams(
                        ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT));
        return bar;
    }
    public void bind(PagedCollection<?> pages) {
        bind(pages::previous, pages::next, pages::refresh);
    }
    public void bind(Runnable previous, Runnable next, Runnable retry) {
        pagePrevious.setOnClickListener(v -> previous.run());
        pageNext.setOnClickListener(v -> next.run());
        pageRetry.setOnClickListener(v -> retry.run());
    }
    public void render(PagedCollection.State<?> state) {
        render(state.page, state.total, state.loading, state.failed);
    }
    public void render(int page, int total, boolean loading, boolean failed) {
        pageStatus.setText(loading ? getContext().getString(R.string.page_loading)
                        : failed           ? getContext().getString(R.string.request_failed)
                        : total == 0
                        ? getContext().getString(R.string.page_empty)
                        : getContext().getString(R.string.page_position, page,
                                  Math.max(1,
                                          (int) (((long) total + PagedCollection.PAGE_SIZE
                                                         - 1)
                                                  / PagedCollection.PAGE_SIZE)),
                                  total));
        boolean multiplePages = total > PagedCollection.PAGE_SIZE;
        pagePrevious.setVisibility(multiplePages ? VISIBLE : GONE);
        pageNext.setVisibility(multiplePages ? VISIBLE : GONE);
        pagePrevious.setEnabled(!loading && page > 1);
        pageNext.setEnabled(!loading && !failed && (long) page * PagedCollection.PAGE_SIZE < total);
        pageRetry.setVisibility(failed ? VISIBLE : GONE);
    }
}
