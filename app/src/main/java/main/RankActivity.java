package main;

import android.app.Activity;
import android.graphics.Color;
import android.os.Bundle;
import android.widget.Button;
import android.widget.ListView;
import android.widget.TextView;

import edu.hitsz.aircraftwar.android.R;

/**
 * 排行榜页面 Activity（Lab 4 Task 1：先搭建排行榜页面骨架、4 难度标签切换与空态展示）。
 */
public class RankActivity extends Activity {

    // 通过 Intent 传递难度和本局结算分数的键名常量
    public static final String EXTRA_DIFFICULTY = "extra_difficulty";
    public static final String EXTRA_SCORE = "extra_score";

    private String currentDifficulty;

    private TextView tvSubtitle;
    private Button tabPeaceful;
    private Button tabEasy;
    private Button tabNormal;
    private Button tabHard;

    @Override
    protected void onCreate(Bundle savedInstanceState) {
        super.onCreate(savedInstanceState);
        setContentView(R.layout.activity_rank);

        // 1. 读取启动参数（默认展示 EASY 难度）
        currentDifficulty = getIntent().getStringExtra(EXTRA_DIFFICULTY);
        if (currentDifficulty == null || currentDifficulty.trim().isEmpty()) {
            currentDifficulty = "EASY";
        }

        // 2. 找到界面控件并绑定 ListView + 空数据视图
        tvSubtitle = findViewById(R.id.tv_rank_subtitle);
        tabPeaceful = findViewById(R.id.tab_peaceful);
        tabEasy = findViewById(R.id.tab_easy);
        tabNormal = findViewById(R.id.tab_normal);
        tabHard = findViewById(R.id.tab_hard);

        ListView lvRank = findViewById(R.id.lv_rank);
        TextView tvEmpty = findViewById(R.id.tv_empty);
        lvRank.setEmptyView(tvEmpty);
        updateTabStyles();

        // 3. 绑定 4 个难度切换标签和“返回主菜单”按钮
        tabPeaceful.setOnClickListener(v -> switchDifficulty("PEACEFUL"));
        tabEasy.setOnClickListener(v -> switchDifficulty("EASY"));
        tabNormal.setOnClickListener(v -> switchDifficulty("NORMAL"));
        tabHard.setOnClickListener(v -> switchDifficulty("HARD"));

        Button btnBack = findViewById(R.id.btn_back);
        btnBack.setOnClickListener(v -> finish());
    }

    private void switchDifficulty(String difficulty) {
        if (difficulty.equals(currentDifficulty)) {
            return;
        }
        currentDifficulty = difficulty;
        updateTabStyles();
    }

    private void updateTabStyles() {
        tvSubtitle.setText("当前难度：" + currentDifficulty + " · 按得分从高到低排名");
        setTabSelected(tabPeaceful, "PEACEFUL".equals(currentDifficulty));
        setTabSelected(tabEasy, "EASY".equals(currentDifficulty));
        setTabSelected(tabNormal, "NORMAL".equals(currentDifficulty));
        setTabSelected(tabHard, "HARD".equals(currentDifficulty));
    }

    private void setTabSelected(Button tab, boolean selected) {
        if (selected) {
            tab.setBackgroundResource(R.drawable.bg_tab_selected);
            tab.setTextColor(Color.WHITE);
        } else {
            tab.setBackgroundResource(R.drawable.btn_outline_cyan);
            tab.setTextColor(0xFFCBD5E1);
        }
    }
}
