package com.example.myhealth.ui.diary;

import android.content.Context;
import android.view.LayoutInflater;
import android.view.View;
import android.view.ViewGroup;
import android.widget.ImageButton;
import android.widget.TextView;

import androidx.annotation.NonNull;
import androidx.recyclerview.widget.RecyclerView;

import com.example.myhealth.R;
import com.example.myhealth.models.FoodItem;

import java.util.ArrayList;
import java.util.List;

public class DishAdapter extends RecyclerView.Adapter<DishAdapter.DishViewHolder> {

    public interface OnDishClickListener {
        void onDishClick(FoodItem dish);
    }

    private List<FoodItem> data = new ArrayList<>();
    private final Context context;
    private final OnDishClickListener listener;

    public DishAdapter(Context context, OnDishClickListener listener) {
        this.context = context;
        this.listener = listener;
    }

    public void setData(List<FoodItem> newData) {
        data.clear();
        data.addAll(newData);
        notifyDataSetChanged();
    }

    @NonNull
    @Override
    public DishViewHolder onCreateViewHolder(@NonNull ViewGroup parent, int viewType) {
        View view = LayoutInflater.from(context).inflate(R.layout.item_dish, parent, false);
        return new DishViewHolder(view);
    }

    @Override
    public void onBindViewHolder(@NonNull DishViewHolder holder, int position) {
        FoodItem dish = data.get(position);
        holder.tvDishName.setText(dish.getName());

        holder.tvDishName.setOnClickListener(v -> listener.onDishClick(dish));
        holder.btnAddDish.setOnClickListener(v -> listener.onDishClick(dish));
    }

    @Override
    public int getItemCount() {
        return data.size();
    }

    static class DishViewHolder extends RecyclerView.ViewHolder {

        TextView tvDishName;
        ImageButton btnAddDish;

        public DishViewHolder(@NonNull View itemView) {
            super(itemView);
            tvDishName = itemView.findViewById(R.id.tvDishName);
            btnAddDish = itemView.findViewById(R.id.btnAddDish);
        }
    }
}
