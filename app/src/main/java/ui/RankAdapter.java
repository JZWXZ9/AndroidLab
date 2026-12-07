package ui;

import android.content.Context;
import android.graphics.Color;
import android.view.LayoutInflater;
import android.view.View;
import android.view.ViewGroup;
import android.widget.BaseAdapter;
import android.widget.Button;
import android.widget.TextView;

import java.util.ArrayList;
import java.util.List;

import dao.Record;
import edu.hitsz.aircraftwar.android.R;

/**
 * 排行榜自定义列表适配器（对照 Lab 4 课件：BaseAdapter + convertView + ViewHolder）。
 * 负责把 List<Record> 中的每一条游戏记录映射到 item_rank.xml 的单行视图中，
 * 并对前三名应用金/银/铜徽章及第一名高亮（同时在普通行显式还原默认样式，避免复用串色）。
 */
public class RankAdapter extends BaseAdapter {

    private static final int FIRST_ROW_BG = 0x28F59E0B;    // 第一名淡金色半透明高亮底色
    private static final int FIRST_SCORE_COLOR = 0xFFFDE047; // 第一名金色分数
    private static final int NORMAL_SCORE_COLOR = 0xFF38BDF8; // 普通行亮青色分数
    private static final int DARK_BADGE_TEXT = 0xFF0F172A;

    private final LayoutInflater inflater;
    private final List<Record> records;
    private final OnDeleteClickListener deleteClickListener;

    public interface OnDeleteClickListener {
        void onDeleteClick(Record record);
    }

    public RankAdapter(Context context, List<Record> records, OnDeleteClickListener deleteClickListener) {
        // LayoutInflater 用于在运行时把 XML 布局文件解析成 View 对象
        this.inflater = LayoutInflater.from(context);
        this.records = new ArrayList<>(records);
        this.deleteClickListener = deleteClickListener;
    }

    /**
     * 更新列表数据源并通知 ListView 重绘。
     */
    public void updateData(List<Record> newRecords) {
        records.clear();
        records.addAll(newRecords);
        // BaseAdapter 系统方法：数据变化后必须调用，否则 ListView 界面不会刷新
        notifyDataSetChanged();
    }

    @Override
    public int getCount() {
        return records.size();
    }

    @Override
    public Record getItem(int position) {
        return records.get(position);
    }

    @Override
    public long getItemId(int position) {
        Record record = records.get(position);
        return record.getId() >= 0 ? record.getId() : position;
    }

    /**
     * 为第 position 行生成或复用视图（ListView 核心回调）。
     * 1. convertView == null 时加载 item_rank.xml 并用 ViewHolder 缓存控件，再 setTag 挂在视图上；
     * 2. convertView != null 时直接 getTag 取出 ViewHolder，避免滚动时反复 findViewById；
     * 3. 按当前 position 绑定文本、删除事件和样式（非第一名必须显式恢复默认样式防止串色）。
     */
    @Override
    public View getView(int position, View convertView, ViewGroup parent) {
        ViewHolder holder;
        if (convertView == null) {
            convertView = inflater.inflate(R.layout.item_rank, parent, false);
            holder = new ViewHolder();
            holder.tvRank = convertView.findViewById(R.id.tv_rank);
            holder.tvName = convertView.findViewById(R.id.tv_name);
            holder.tvTime = convertView.findViewById(R.id.tv_time);
            holder.tvScore = convertView.findViewById(R.id.tv_score);
            holder.btnDelete = convertView.findViewById(R.id.btn_delete);
            convertView.setTag(holder);
        } else {
            holder = (ViewHolder) convertView.getTag();
        }

        Record record = records.get(position);
        int displayRank = record.getRank() > 0 ? record.getRank() : (position + 1);
        holder.tvRank.setText(String.valueOf(displayRank));
        holder.tvName.setText(record.getPlayerName());
        holder.tvTime.setText(record.getRecordTime());
        holder.tvScore.setText(String.valueOf(record.getScore()));
        // 复用列表行时重新绑定当前记录，确保删除的是这一行的数据。
        holder.btnDelete.setFocusable(false);
        holder.btnDelete.setOnClickListener(v -> deleteClickListener.onDeleteClick(record));

        // 按名次设置徽章与高亮：所有分支都要明确赋值，避免 convertView 复用导致样式串行
        if (position == 0) {
            convertView.setBackgroundColor(FIRST_ROW_BG);
            holder.tvRank.setBackgroundResource(R.drawable.bg_rank_badge_gold);
            holder.tvRank.setTextColor(DARK_BADGE_TEXT);
            holder.tvScore.setTextColor(FIRST_SCORE_COLOR);
        } else if (position == 1) {
            convertView.setBackgroundColor(Color.TRANSPARENT);
            holder.tvRank.setBackgroundResource(R.drawable.bg_rank_badge_silver);
            holder.tvRank.setTextColor(DARK_BADGE_TEXT);
            holder.tvScore.setTextColor(NORMAL_SCORE_COLOR);
        } else if (position == 2) {
            convertView.setBackgroundColor(Color.TRANSPARENT);
            holder.tvRank.setBackgroundResource(R.drawable.bg_rank_badge_bronze);
            holder.tvRank.setTextColor(Color.WHITE);
            holder.tvScore.setTextColor(NORMAL_SCORE_COLOR);
        } else {
            convertView.setBackgroundColor(Color.TRANSPARENT);
            holder.tvRank.setBackgroundResource(R.drawable.bg_rank_badge_normal);
            holder.tvRank.setTextColor(Color.WHITE);
            holder.tvScore.setTextColor(NORMAL_SCORE_COLOR);
        }

        return convertView;
    }

    /**
     * 静态 ViewHolder 类，缓存单行布局中的控件引用以提升 ListView 滚动流畅度。
     */
    private static class ViewHolder {
        TextView tvRank;
        TextView tvName;
        TextView tvTime;
        TextView tvScore;
        Button btnDelete;
    }
}
