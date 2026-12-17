package main;

import android.app.Activity;
import android.app.AlertDialog;
import android.graphics.Color;
import android.os.Bundle;
import android.widget.Button;
import android.widget.EditText;
import android.widget.ListView;
import android.widget.TextView;
import android.widget.Toast;

import java.util.Collections;
import java.util.List;

import dao.RankingListManager;
import dao.Record;
import dao.RecordDao;
import edu.hitsz.aircraftwar.android.R;
import net.CloudRankClient;
import ui.RankAdapter;

/**
 * 排行榜页面，按难度切换云端榜和本地 SQLite 榜单。
 */
public class RankActivity extends Activity {

    // 通过 Intent 传递难度和本局结算分数的键名常量
    public static final String EXTRA_DIFFICULTY = "extra_difficulty";
    public static final String EXTRA_SCORE = "extra_score";

    private String currentDifficulty;
    private boolean isCloudMode = true;
    private int cloudRequestId;
    private RecordDao recordDao;
    private RankAdapter adapter;

    private TextView tvSubtitle;
    private Button btnModeCloud;
    private Button btnModeLocal;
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
        btnModeCloud = findViewById(R.id.btn_mode_cloud);
        btnModeLocal = findViewById(R.id.btn_mode_local);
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
        adapter = new RankAdapter(this, Collections.emptyList(), this::showDeleteRecordDialog);
        lvRank.setAdapter(adapter);
        refreshRanks();

        // 4. 绑定榜单模式、难度标签和“返回主菜单”按钮
        btnModeCloud.setOnClickListener(v -> switchMode(true));
        btnModeLocal.setOnClickListener(v -> switchMode(false));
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

    private void switchMode(boolean cloud) {
        isCloudMode = cloud;
        refreshRanks();
    }

    /** 切换对应难度的 DAO 实例并刷新当前榜单。 */
    private void switchDifficulty(String difficulty) {
        if (difficulty.equals(currentDifficulty)) {
            return;
        }
        if (recordDao != null) {
            recordDao.close();
        }
        currentDifficulty = difficulty;
        recordDao = new RankingListManager(this, currentDifficulty);
        refreshRanks();
    }

    private void refreshRanks() {
        updateTabStyles();
        if (!isCloudMode) {
            adapter.updateData(recordDao.getAllRecords());
            return;
        }

        // 切榜时先清空旧记录，避免用本地 ID 删除云端记录。只采用最后一次查榜的结果。
        adapter.updateData(Collections.emptyList());
        String difficulty = currentDifficulty;
        int requestId = ++cloudRequestId;
        new Thread(() -> {
            List<Record> records = CloudRankClient.fetchRanks(difficulty);
            runOnUiThread(() -> {
                if (!isCurrentCloud(difficulty) || requestId != cloudRequestId) {
                    return;
                }
                if (records == null) {
                    Toast.makeText(this, "云端榜加载失败", Toast.LENGTH_SHORT).show();
                } else {
                    adapter.updateData(records);
                }
            });
        }).start();
    }

    private boolean isCurrentCloud(String difficulty) {
        return !isFinishing() && !isDestroyed() && isCloudMode && currentDifficulty.equals(difficulty);
    }

    /**
     * 根据当前选中的难度高亮对应顶部标签并更新副标题。
     */
    private void updateTabStyles() {
        tvSubtitle.setText("当前难度：" + currentDifficulty + " · 按得分从高到低排名");
        setTabSelected(btnModeCloud, isCloudMode);
        setTabSelected(btnModeLocal, !isCloudMode);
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

    /** 仅删除当前榜单中的记录，云端和本地的 ID 相互独立。 */
    private void showDeleteRecordDialog(Record record) {
        new AlertDialog.Builder(this)
                .setTitle(isCloudMode ? "删除云端记录" : "删除本地记录")
                .setMessage("确定删除玩家「" + record.getPlayerName()
                        + "」的记录吗？\n得分：" + record.getScore())
                .setPositiveButton("删除", (dialog, which) -> {
                    if (isCloudMode) {
                        deleteCloudRank(record.getId());
                    } else {
                        recordDao.deleteRecord(record.getId());
                        adapter.updateData(recordDao.getAllRecords());
                    }
                })
                .setNegativeButton("取消", null)
                .show();
    }

    private void deleteCloudRank(long id) {
        String difficulty = currentDifficulty;
        new Thread(() -> {
            boolean deleted = CloudRankClient.deleteRank(id);
            runOnUiThread(() -> {
                if (!isCurrentCloud(difficulty)) {
                    return;
                }
                if (!deleted) {
                    Toast.makeText(this, "云端删除失败，记录可能已不存在", Toast.LENGTH_SHORT).show();
                }
                refreshRanks();
            });
        }).start();
    }

    /** 游戏结束后先保存到本地，再将同一条成绩上传到云端。 */
    private void showSaveScoreDialog(int finalScore) {
        EditText etName = new EditText(this);
        etName.setHint("请输入玩家名（默认 Player）");
        etName.setText(getSharedPreferences("battle", MODE_PRIVATE).getString("player_name", ""));
        etName.setSelection(etName.length());

        new AlertDialog.Builder(this)
                .setTitle("本局得分：" + finalScore)
                .setMessage("输入玩家名保存到 " + currentDifficulty + " 本地榜和云端榜：")
                .setView(etName)
                .setPositiveButton("保存", (dialog, which) -> {
                    String name = etName.getText().toString().trim();
                    if (name.isEmpty()) {
                        name = "Player";
                    }
                    Record record = new Record(name, finalScore);
                    recordDao.addRecord(record);
                    uploadRank(currentDifficulty, record);
                })
                .setNegativeButton("暂不保存", null)
                .show();
    }

    private void uploadRank(String difficulty, Record record) {
        new Thread(() -> {
            boolean uploaded = CloudRankClient.uploadRank(difficulty, record) >= 0;
            runOnUiThread(() -> {
                if (isFinishing() || isDestroyed()) {
                    return;
                }
                if (difficulty.equals(currentDifficulty) && (uploaded || !isCloudMode)) {
                    refreshRanks();
                }
                String message = uploaded ? "成绩已保存到本地和云端" : "成绩已保存到本地，云端上传失败";
                Toast.makeText(this, message, Toast.LENGTH_SHORT).show();
            });
        }).start();
    }

    @Override
    protected void onDestroy() {
        super.onDestroy();
        if (recordDao != null) {
            recordDao.close();
        }
    }
}
