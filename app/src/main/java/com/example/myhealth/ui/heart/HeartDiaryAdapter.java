package com.example.myhealth.ui.heart;

import android.view.LayoutInflater;
import android.view.View;
import android.view.ViewGroup;
import android.widget.TextView;

import androidx.annotation.NonNull;
import androidx.recyclerview.widget.RecyclerView;

import com.example.myhealth.R;
import com.example.myhealth.time.ApiDateTime;

import java.util.List;

public class HeartDiaryAdapter extends RecyclerView.Adapter<HeartDiaryAdapter.ViewHolder> {

    private final List<HeartParameterDto> data;

    public HeartDiaryAdapter(List<HeartParameterDto> data) {
        this.data = data;
    }

    @NonNull
    @Override
    public ViewHolder onCreateViewHolder(@NonNull ViewGroup parent, int viewType) {
        View view = LayoutInflater.from(parent.getContext())
                .inflate(R.layout.item_heart_parameter, parent, false);
        return new ViewHolder(view);
    }

    @Override
    public void onBindViewHolder(@NonNull ViewHolder holder, int position) {
        HeartParameterDto item = data.get(position);
        holder.timeText.setText(ApiDateTime.format(item.datetime, "HH:mm"));
        holder.dateText.setText(ApiDateTime.format(item.datetime, "dd.MM.yyyy"));
        holder.systolaText.setText(String.valueOf(item.systola));
        holder.dyastolaText.setText(String.valueOf(item.diastola));
        holder.heartbeatText.setText(String.valueOf(item.heartbeat));
    }

    @Override
    public int getItemCount() {
        return data.size();
    }

    static class ViewHolder extends RecyclerView.ViewHolder {
        TextView timeText, dateText, systolaText, dyastolaText, heartbeatText;
        ViewHolder(@NonNull View itemView) {
            super(itemView);
            timeText = itemView.findViewById(R.id.timeText);
            dateText = itemView.findViewById(R.id.dateText);
            systolaText = itemView.findViewById(R.id.systolaText);
            dyastolaText = itemView.findViewById(R.id.dyastolaText);
            heartbeatText = itemView.findViewById(R.id.heartbeatText);
        }
    }
}
