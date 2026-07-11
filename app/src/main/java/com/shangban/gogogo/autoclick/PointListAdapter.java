package com.shangban.gogogo.autoclick;

import android.text.TextUtils;
import android.view.LayoutInflater;
import android.view.View;
import android.view.ViewGroup;
import android.widget.Button;
import android.widget.EditText;
import android.widget.TextView;

import androidx.annotation.NonNull;
import androidx.recyclerview.widget.RecyclerView;

import com.shangban.gogogo.R;

import java.util.ArrayList;
import java.util.List;

public class PointListAdapter extends RecyclerView.Adapter<PointListAdapter.ViewHolder> {

    private List<ClickPoint> points = new ArrayList<>();
    private OnPointClickListener listener;

    public interface OnPointClickListener {
        void onDeleteClick(int position);
        void onDelayChange(int position, int delay);
    }

    public PointListAdapter(List<ClickPoint> points, OnPointClickListener listener) {
        this.points = points;
        this.listener = listener;
    }

    public void updatePoints(List<ClickPoint> points) {
        this.points = points;
        notifyDataSetChanged();
    }

    @NonNull
    @Override
    public ViewHolder onCreateViewHolder(@NonNull ViewGroup parent, int viewType) {
        View view = LayoutInflater.from(parent.getContext())
                .inflate(R.layout.item_point, parent, false);
        return new ViewHolder(view);
    }

    @Override
    public void onBindViewHolder(@NonNull ViewHolder holder, int position) {
        ClickPoint point = points.get(position);
        holder.tvPointIndex.setText((position + 1) + ".");
        holder.tvPointCoord.setText(point.getX() + "," + point.getY());
        holder.etPointDelay.setText(String.valueOf(point.getDelayMs()));

        holder.etPointDelay.setOnFocusChangeListener((v, hasFocus) -> {
            if (!hasFocus && listener != null) {
                String text = holder.etPointDelay.getText().toString();
                if (!TextUtils.isEmpty(text)) {
                    try {
                        int delay = Integer.parseInt(text);
                        listener.onDelayChange(position, delay);
                    } catch (NumberFormatException e) {}
                }
            }
        });

        holder.btnDelete.setOnClickListener(v -> {
            if (listener != null) listener.onDeleteClick(position);
        });
    }

    @Override
    public int getItemCount() {
        return points.size();
    }

    static class ViewHolder extends RecyclerView.ViewHolder {
        TextView tvPointIndex, tvPointCoord;
        EditText etPointDelay;
        Button btnDelete;

        ViewHolder(View itemView) {
            super(itemView);
            tvPointIndex = itemView.findViewById(R.id.tv_point_index);
            tvPointCoord = itemView.findViewById(R.id.tv_point_coord);
            etPointDelay = itemView.findViewById(R.id.et_point_delay);
            btnDelete = itemView.findViewById(R.id.btn_delete_point);
        }
    }
}