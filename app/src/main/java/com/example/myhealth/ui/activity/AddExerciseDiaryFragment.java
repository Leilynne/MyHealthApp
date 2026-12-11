package com.example.myhealth.ui.activity;

import android.os.Bundle;
import android.view.*;
import android.widget.EditText;
import androidx.annotation.NonNull;
import androidx.fragment.app.Fragment;
import androidx.navigation.fragment.NavHostFragment;
import androidx.recyclerview.widget.*;
import com.example.myhealth.R;
import com.example.myhealth.ui.paging.*;
import java.util.*;

public class AddExerciseDiaryFragment extends Fragment {
    private PagedCollection<ExerciseItem> pages;
    private final android.os.Handler handler =
            new android.os.Handler(android.os.Looper.getMainLooper());
    @Override
    public View onCreateView(@NonNull LayoutInflater inflater, ViewGroup container, Bundle state) {
        View root = inflater.inflate(R.layout.add_excersise_diary, container, false);
        RecyclerView list = root.findViewById(R.id.rvExercises);
        list.setLayoutManager(new LinearLayoutManager(requireContext()));
        ExerciseAdapter adapter = new ExerciseAdapter(new ArrayList<>(), item -> {
            Bundle args = new Bundle();
            args.putInt("exerciseId", item.id);
            NavHostFragment.findNavController(this).navigate(
                    R.id.action_addExerciseDiary_to_exerciseDetail, args);
        });
        list.setAdapter(adapter);
        root.findViewById(R.id.ToAddExercise)
                .setOnClickListener(v
                        -> NavHostFragment.findNavController(this).navigate(
                                R.id.action_addExerciseDiary_to_newCustomExercise));
        PagingBar bar = PagingBar.below(list);
        pages = new PagedCollection<>("exercise", ExerciseItem.class, result -> {
            bar.render(result);
            adapter.updateList(result.rows);
            list.scrollToPosition(0);
        });
        bar.bind(pages);
        EditText search = root.findViewById(R.id.etSearchExercise);
        search.addTextChangedListener(
                new SearchWatcher(handler, () -> pages.search(search.getText().toString())));
        pages.search("");
        return root;
    }
    @Override
    public void onDestroyView() {
        handler.removeCallbacksAndMessages(null);
        pages.cancel();
        super.onDestroyView();
    }
}
