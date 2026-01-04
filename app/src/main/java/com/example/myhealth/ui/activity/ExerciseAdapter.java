package com.example.myhealth.ui.activity;

import android.view.LayoutInflater;
import android.view.View;
import android.view.ViewGroup;
import android.widget.TextView;

import androidx.annotation.NonNull;
import androidx.recyclerview.widget.RecyclerView;

import com.example.myhealth.R;
import com.example.myhealth.ui.activity.ExerciseItem;

import java.util.List;

public class ExerciseAdapter extends RecyclerView.Adapter<ExerciseAdapter.ViewHolder> {

        public interface OnItemClickListener {
            void onClick(ExerciseItem item);
        }

        private final List<ExerciseItem> items;
        private final OnItemClickListener listener;

        public ExerciseAdapter(List<ExerciseItem> items, OnItemClickListener listener) {
            this.items = items;
            this.listener = listener;
        }

        @NonNull
        @Override
        public ViewHolder onCreateViewHolder(@NonNull ViewGroup parent, int viewType) {
            View view = LayoutInflater.from(parent.getContext())
                    .inflate(R.layout.item_exercise, parent, false);
            return new ViewHolder(view);
        }

        @Override
        public void onBindViewHolder(@NonNull ViewHolder holder, int position) {
            ExerciseItem item = items.get(position);
            holder.name.setText(item.name);
            holder.itemView.setOnClickListener(v -> listener.onClick(item));
        }

        @Override
        public int getItemCount() {
            return items.size();
        }

        static class ViewHolder extends RecyclerView.ViewHolder {
            TextView name;
            ViewHolder(View itemView) {
                super(itemView);
                name = itemView.findViewById(R.id.tvExerciseName);
            }
        }

        // Добавляем метод для обновления списка
        public void updateList(List<ExerciseItem> newList) {
            items.clear();
            items.addAll(newList);
            notifyDataSetChanged();
        }
}
