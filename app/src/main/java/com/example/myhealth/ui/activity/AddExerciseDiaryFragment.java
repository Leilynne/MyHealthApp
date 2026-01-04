package com.example.myhealth.ui.activity;

import android.os.Bundle;
import android.text.Editable;
import android.text.TextWatcher;
import android.util.Log;
import android.view.LayoutInflater;
import android.view.View;
import android.view.ViewGroup;
import android.widget.Button;
import android.widget.EditText;

import androidx.annotation.NonNull;
import androidx.fragment.app.Fragment;
import androidx.navigation.fragment.NavHostFragment;
import androidx.recyclerview.widget.LinearLayoutManager;
import androidx.recyclerview.widget.RecyclerView;

import com.example.myhealth.R;
import com.example.myhealth.ui.activity.ExerciseItem;
import com.example.myhealth.models.ExerciseListResponse;
import com.example.myhealth.network.ApiClient;
import com.example.myhealth.ui.activity.ExerciseRepository;

import java.util.ArrayList;

import retrofit2.Call;
import retrofit2.Callback;
import retrofit2.Response;

public class AddExerciseDiaryFragment extends Fragment {

    private ExerciseRepository repository;
    private final ArrayList<ExerciseItem> items = new ArrayList<>();
    private ExerciseAdapter adapter;

    private final ArrayList<ExerciseItem> allItems = new ArrayList<>(); // весь список упражнений
    private final ArrayList<ExerciseItem> filteredItems = new ArrayList<>(); // фильтрованный для адаптера


    @Override
    public View onCreateView(
            @NonNull LayoutInflater inflater,
            ViewGroup container,
            Bundle savedInstanceState
    ) {
        View view = inflater.inflate(R.layout.add_excersise_diary, container, false);

        repository = new ExerciseRepository(requireContext(), ApiClient.getApiService());

        RecyclerView rv = view.findViewById(R.id.rvExercises);
        rv.setLayoutManager(new LinearLayoutManager(requireContext()));

        adapter = new ExerciseAdapter(items, item -> {
            Bundle args = new Bundle();
            args.putInt("exerciseId", item.id);
            NavHostFragment.findNavController(this)
                    .navigate(R.id.action_addExerciseDiary_to_exerciseDetail, args);
        });

        Button addCustomBtn = view.findViewById(R.id.ToAddExercise);
        addCustomBtn.setOnClickListener(v -> {
            // Навигация на экран нового упражнения
            androidx.navigation.fragment.NavHostFragment.findNavController(this)
                    .navigate(R.id.action_addExerciseDiary_to_newCustomExercise);
        });


        rv.setAdapter(adapter);

        EditText searchField = view.findViewById(R.id.etSearchExercise);

        searchField.addTextChangedListener(new TextWatcher() {
            @Override
            public void beforeTextChanged(CharSequence s, int start, int count, int after) {}

            @Override
            public void onTextChanged(CharSequence s, int start, int before, int count) {
                filterExercises(s.toString());
            }

            @Override
            public void afterTextChanged(Editable s) {}
        });

        loadExercises();
        return view;
    }

    private void filterExercises(String query) {
        ArrayList<ExerciseItem> filtered = new ArrayList<>();
        if (query.isEmpty()) {
            filtered.addAll(allItems);
        } else {
            String lower = query.toLowerCase();
            for (ExerciseItem item : allItems) {
                if (item.name.toLowerCase().contains(lower)) {
                    filtered.add(item);
                }
            }
        }
        adapter.updateList(filtered);
    }

    private void loadExercises() {
        Call<ExerciseListResponse> call = repository.getExercises();
        if (call == null) {
            Log.d("EXERCISE", "Call is null, token missing?");
            return;
        }

        call.enqueue(new Callback<ExerciseListResponse>() {
            @Override
            public void onResponse(Call<ExerciseListResponse> call, Response<ExerciseListResponse> response) {
                if (!response.isSuccessful() || response.body() == null || response.body().member == null) return;

                allItems.clear();
                allItems.addAll(response.body().member);

                filterExercises(""); // показать все упражнения изначально

                ExerciseListResponse body = response.body();
                if (body == null || body.member == null) {
                    Log.d("EXERCISE", "Body or member null");
                    return;
                }

                Log.d("EXERCISE", "Items received: " + body.member.size());
                for (ExerciseItem item : body.member) {
                    Log.d("EXERCISE", "Item: " + item.id + " " + item.name);
                }

                items.clear();
                items.addAll(body.member);
                adapter.notifyDataSetChanged();
            }


            @Override
            public void onFailure(Call<ExerciseListResponse> call, Throwable t) {
                Log.d("EXERCISE", "Failure: " + t.getMessage());
            }
        });
    }
}
