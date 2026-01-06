package com.example.myhealth.ui.notification;

import android.content.Context;
import android.content.Intent;
import android.view.LayoutInflater;
import android.view.View;
import android.view.ViewGroup;
import android.widget.TextView;

import androidx.annotation.NonNull;
import androidx.recyclerview.widget.RecyclerView;

import com.example.myhealth.R;

import java.util.List;

public class LsAdapter extends RecyclerView.Adapter<LsAdapter.LsViewHolder> {

    private final List<Medicine> medicineList;
    private final Context context;
    private final String timeOfDay;

    public LsAdapter(Context context, List<Medicine> medicineList, String timeOfDay) {
        this.context = context;
        this.medicineList = medicineList;
        this.timeOfDay = timeOfDay;
    }

    @NonNull
    @Override
    public LsViewHolder onCreateViewHolder(@NonNull ViewGroup parent, int viewType) {
        View view = LayoutInflater.from(parent.getContext())
                .inflate(R.layout.item_ls, parent, false);
        return new LsViewHolder(view);
    }

    @Override
    public void onBindViewHolder(@NonNull LsViewHolder holder, int position) {
        Medicine medicine = medicineList.get(position);
        holder.tvItemNameLs.setText(medicine.getName());

        holder.itemView.setOnClickListener(v -> {
            Intent intent = new Intent(context, AddLsDiaryActivity.class);
            intent.putExtra("medicine_id", medicine.getId());
            intent.putExtra("medicine_name", medicine.getName());
            intent.putExtra("medicine_description", medicine.getDescription());
            intent.putExtra("time_of_day", timeOfDay);
            context.startActivity(intent);
        });
    }

    @Override
    public int getItemCount() {
        return medicineList.size();
    }

    static class LsViewHolder extends RecyclerView.ViewHolder {
        TextView tvItemNameLs;

        LsViewHolder(@NonNull View itemView) {
            super(itemView);
            tvItemNameLs = itemView.findViewById(R.id.tvItemNameLs);
        }
    }
}
