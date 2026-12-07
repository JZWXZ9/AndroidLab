package main;

import android.app.Activity;
import android.app.AlertDialog;
import android.graphics.Color;
import android.os.Bundle;
import android.widget.Button;
import android.widget.EditText;
import android.widget.ListView;
import android.widget.TextView;

import dao.RankingListManager;
import dao.Record;
import dao.RecordDao;
import edu.hitsz.aircraftwar.android.R;
import ui.RankAdapter;

/**
 * 排行榜页面 Activity，通过 RecordDao 读写对应难度的 SQLite 榜单。
 */
public class RankActivity extends Activity {

    // 通过 Intent 传递难度和本局结算分数的键名常量
    public static final String EXTRA_DIFFICULTY = "extra_difficulty";
    public static final String EXTRA_SCORE = "extra_score";

    private String currentDifficulty;
    private RecordDao recordDao;
    private RankAdapter adapter;

    private TextView tvSubtitle;
    private Button tabPeaceful;
    private Button tabEasy;
    private Button tabNormal;
    private Button tabHard;

    @Override
    protected void onCreate(Bundle savedInstanceState) {
        super.onCreate(savedInstanceState);
        setContentView(R.layout.activity_rank);

        // 1. 读取启动参数（默认展示 EASY 难度；若不是从游戏结束跳入则 score 为 -1）
        currentDifficulty = getIntent().getStringExtra(EXTRA_DIFFICULTY);
        if (currentDifficulty == null || currentDifficulty.trim().isEmpty()) {
            currentDifficulty = "EASY";
        }
        int incomingScore = getIntent().getIntExtra(EXTRA_SCORE, -1);

        // 2. 找到界面控件并绑定 ListView + 空数据视图
        tvSubtitle = findViewById(R.id.tv_rank_subtitle);
        tabPeaceful = findViewById(R.id.tab_peaceful);
        tabEasy = findViewById(R.id.tab_easy);
        tabNormal = findViewById(R.id.tab_normal);
        tabHard = findViewById(R.id.tab_hard);

        ListView lvRank = findViewById(R.id.lv_rank);
        TextView tvEmpty = findViewById(R.id.tv_empty);
        // 系统方法：当 Adapter 数据为空时自动隐藏 ListView 并显示 tvEmpty
        lvRank.setEmptyView(tvEmpty);

        // 3. 初始化 DAO 与自定义适配器，并加载对应难度的排行榜数据
        recordDao = new RankingListManager(this, currentDifficulty);
        adapter = new RankAdapter(this, recordDao.getAllRecords(), this::showDeleteRecordDialog);
        lvRank.setAdapter(adapter);
        updateTabStyles();

        // 4. 绑定 4 个难度切换标签和“返回主菜单”按钮
        tabPeaceful.setOnClickListener(v -> switchDifficulty("PEACEFUL"));
        tabEasy.setOnClickListener(v -> switchDifficulty("EASY"));
        tabNormal.setOnClickListener(v -> switchDifficulty("NORMAL"));
        tabHard.setOnClickListener(v -> switchDifficulty("HARD"));

        Button btnBack = findViewById(R.id.btn_back);
        btnBack.setOnClickListener(v -> finish());

        // 5. 若由游戏结束页带分跳转过来，自动弹出录入框保存本局成绩并刷新列表
        if (incomingScore >= 0) {
            showSaveScoreDialog(incomingScore);
        }
    }

    /**
     * 切换当前查看的难度榜单：切换对应难度的 DAO 实例并刷新 ListView。
     */
    private void switchDifficulty(String difficulty) {
        if (difficulty.equals(currentDifficulty)) {
            return;
        }
        if (recordDao != null) {
            recordDao.close();
        }
        currentDifficulty = difficulty;
        recordDao = new RankingListManager(this, currentDifficulty);
        adapter.updateData(recordDao.getAllRecords());
        updateTabStyles();
    }

    /**
     * 根据当前选中的难度高亮对应顶部标签并更新副标题。
     */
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

    /** 确认后按数据库记录 ID 删除，并重新加载当前难度的榜单。 */
    private void showDeleteRecordDialog(Record record) {
        new AlertDialog.Builder(this)
                .setTitle("删除记录")
                .setMessage("确定删除玩家「" + record.getPlayerName()
                        + "」的记录吗？\n得分：" + record.getScore())
                .setPositiveButton("删除", (dialog, which) -> {
                    recordDao.deleteRecord(record.getId());
                    adapter.updateData(recordDao.getAllRecords());
                })
                .setNegativeButton("取消", null)
                .show();
    }

    /**
     * 游戏结束带分跳入时弹出的“保存本局成绩”弹窗，保存后调用 adapter.updateData() 刷新列表。
     */
    private void showSaveScoreDialog(int finalScore) {
        EditText etName = new EditText(this);
        etName.setHint("请输入玩家名（默认 Player）");

        new AlertDialog.Builder(this)
                .setTitle("本局得分：" + finalScore)
                .setMessage("输入玩家名保存到 " + currentDifficulty + " 排行榜：")
                .setView(etName)
                .setPositiveButton("保存", (dialog, which) -> {
                    String name = etName.getText().toString().trim();
                    if (name.isEmpty()) {
                        name = "Player";
                    }
                    recordDao.addRecord(new Record(name, finalScore));
                    adapter.updateData(recordDao.getAllRecords());
                })
                .setNegativeButton("暂不保存", null)
                .show();
    }

    @Override
    protected void onDestroy() {
        super.onDestroy();
        if (recordDao != null) {
            recordDao.close();
        }
    }
}
