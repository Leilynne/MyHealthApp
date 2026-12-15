package com.example.myhealth.ui.paging;

import android.content.Context;
import android.util.AttributeSet;
import android.view.ViewGroup;
import android.widget.LinearLayout;
import androidx.recyclerview.widget.RecyclerView;
import com.example.myhealth.R;
import com.example.myhealth.databinding.ViewPagingBinding;

public final class PagingBar extends LinearLayout {
    private final ViewPagingBinding binding;
    public PagingBar(Context context, AttributeSet attrs) {
        super(context, attrs);
        setOrientation(VERTICAL);
        binding = ViewPagingBinding.inflate(android.view.LayoutInflater.from(context), this);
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
        binding.pagePrevious.setOnClickListener(v -> pages.previous());
        binding.pageNext.setOnClickListener(v -> pages.next());
        binding.pageRetry.setOnClickListener(v -> pages.refresh());
    }
    public void render(PagedCollection.State<?> state) {
        binding.pageStatus.setText(state.loading ? getContext().getString(R.string.page_loading)
                        : state.failed           ? getContext().getString(R.string.request_failed)
                        : state.total == 0
                        ? getContext().getString(R.string.page_empty)
                        : getContext().getString(R.string.page_position, state.page,
                                  Math.max(1,
                                          (int) (((long) state.total + PagedCollection.PAGE_SIZE
                                                         - 1)
                                                  / PagedCollection.PAGE_SIZE)),
                                  state.total));
        boolean multiplePages = state.total > PagedCollection.PAGE_SIZE;
        binding.pagePrevious.setVisibility(multiplePages ? VISIBLE : GONE);
        binding.pageNext.setVisibility(multiplePages ? VISIBLE : GONE);
        binding.pagePrevious.setEnabled(!state.loading && state.page > 1);
        binding.pageNext.setEnabled(!state.loading && !state.failed && state.hasNext());
        binding.pageRetry.setVisibility(state.failed ? VISIBLE : GONE);
    }
}
