package com.shangban.gogogo.autoclick;

import android.view.LayoutInflater;
import android.view.View;
import android.view.ViewGroup;
import android.widget.Button;
import android.widget.TextView;

import androidx.annotation.NonNull;
import androidx.recyclerview.widget.RecyclerView;

import com.shangban.gogogo.R;

import java.util.ArrayList;
import java.util.List;

public class GroupListAdapter extends RecyclerView.Adapter<GroupListAdapter.ViewHolder> {

    private List<ClickGroup> groups = new ArrayList<>();
    private OnGroupActionListener listener;

    public interface OnGroupActionListener {
        void onEdit(int position);
        void onDelete(int position);
        void onSelect(int position);
    }

    public GroupListAdapter(OnGroupActionListener listener) {
        this.listener = listener;
    }

    public void updateGroups(List<ClickGroup> groups) {
        this.groups = groups;
        notifyDataSetChanged();
    }

    @NonNull
    @Override
    public ViewHolder onCreateViewHolder(@NonNull ViewGroup parent, int viewType) {
        View view = LayoutInflater.from(parent.getContext())
                .inflate(R.layout.item_group, parent, false);
        return new ViewHolder(view);
    }

    @Override
    public void onBindViewHolder(@NonNull ViewHolder holder, int position) {
        ClickGroup group = groups.get(position);
        holder.tvGroupName.setText(group.getName());
        holder.tvGroupInfo.setText(group.getPointCount() + "个点 | 循环间隔:" + group.getLoopInterval() + "秒");

        holder.btnSelect.setOnClickListener(v -> {
            if (listener != null) listener.onSelect(position);
        });
        holder.btnEdit.setOnClickListener(v -> {
            if (listener != null) listener.onEdit(position);
        });
        holder.btnDelete.setOnClickListener(v -> {
            if (listener != null) listener.onDelete(position);
        });
    }

    @Override
    public int getItemCount() {
        return groups.size();
    }

    static class ViewHolder extends RecyclerView.ViewHolder {
        TextView tvGroupName, tvGroupInfo;
        Button btnSelect, btnEdit, btnDelete;

        ViewHolder(View itemView) {
            super(itemView);
            tvGroupName = itemView.findViewById(R.id.tv_group_name);
            tvGroupInfo = itemView.findViewById(R.id.tv_group_info);
            btnSelect = itemView.findViewById(R.id.btn_select);
            btnEdit = itemView.findViewById(R.id.btn_edit);
            btnDelete = itemView.findViewById(R.id.btn_delete);
        }
    }
}