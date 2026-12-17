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

import dao.Record;
import edu.hitsz.aircraftwar.android.R;
import net.CloudRankClient;
import ui.RankAdapter;

/** 按难度查询云端排行榜，上传或删除成绩。 */
public class RankActivity extends Activity {

    // 定义用 Intent 传递难度和分数的键名
    public static final String EXTRA_DIFFICULTY = "extra_difficulty";
    public static final String EXTRA_SCORE = "extra_score";

    // 记录当前选中的游戏难度
    private String currentDifficulty;
    // 用递增的编号区分先后发出的查榜请求
    private int cloudRequestId;
    // 用适配器展示服务端返回的成绩
    private RankAdapter adapter;

    // 保存副标题和四个难度标签的引用
    private TextView tvSubtitle;
    private Button tabPeaceful;
    private Button tabEasy;
    private Button tabNormal;
    private Button tabHard;

    // 创建排行榜页面，加载数据并绑定按钮事件
    @Override
    protected void onCreate(Bundle savedInstanceState) {
        super.onCreate(savedInstanceState);
        // 用 setContentView 加载排行榜布局
        setContentView(R.layout.activity_rank);

        // 从 Intent 读取难度，未指定时用 EASY
        currentDifficulty = getIntent().getStringExtra(EXTRA_DIFFICULTY);
        if (currentDifficulty == null || currentDifficulty.trim().isEmpty()) {
            currentDifficulty = "EASY";
        }
        // 读取本局得分，用 -1 表示没有传入分数
        int incomingScore = getIntent().getIntExtra(EXTRA_SCORE, -1);

        // 找到副标题和四个难度标签
        tvSubtitle = findViewById(R.id.tv_rank_subtitle);
        tabPeaceful = findViewById(R.id.tab_peaceful);
        tabEasy = findViewById(R.id.tab_easy);
        tabNormal = findViewById(R.id.tab_normal);
        tabHard = findViewById(R.id.tab_hard);

        // 找到榜单列表和空榜时的提示文字
        ListView lvRank = findViewById(R.id.lv_rank);
        TextView tvEmpty = findViewById(R.id.tv_empty);
        // setEmptyView 让列表为空时自动显示提示
        lvRank.setEmptyView(tvEmpty);

        // 用空列表初始化适配器，删除前弹窗确认
        adapter = new RankAdapter(this, Collections.emptyList(), this::showDeleteRecordDialog);
        // 为 ListView 绑定适配器，首次加载榜单
        lvRank.setAdapter(adapter);
        refreshRanks();

        // 给四个难度标签绑定点击事件
        tabPeaceful.setOnClickListener(v -> switchDifficulty("PEACEFUL"));
        tabEasy.setOnClickListener(v -> switchDifficulty("EASY"));
        tabNormal.setOnClickListener(v -> switchDifficulty("NORMAL"));
        tabHard.setOnClickListener(v -> switchDifficulty("HARD"));

        // 点击返回时用 finish 关闭当前页面
        Button btnBack = findViewById(R.id.btn_back);
        btnBack.setOnClickListener(v -> finish());

        // 如果传入了本局分数，就弹出保存对话框
        if (incomingScore >= 0) {
            showSaveScoreDialog(incomingScore);
        }
    }

    /** 切换难度并刷新当前榜单。 */
    private void switchDifficulty(String difficulty) {
        // 重复点击当前难度时直接返回
        if (difficulty.equals(currentDifficulty)) {
            return;
        }
        // 清空上一难度的成绩，再查询新榜单
        currentDifficulty = difficulty;
        adapter.updateData(Collections.emptyList());
        refreshRanks();
    }

    // 按当前难度查询云端排行榜
    private void refreshRanks() {
        // 先更新副标题和难度标签
        updateTabStyles();
        // 记下本次查询的难度，分配新的请求编号
        String difficulty = currentDifficulty;
        int requestId = ++cloudRequestId;
        // 用 new Thread 在后台查榜，避免界面卡顿
        new Thread(() -> {
            List<Record> records = CloudRankClient.fetchRanks(difficulty);
            // 用 runOnUiThread 切回主线程
            runOnUiThread(() -> {
                // 页面退出或已有更新的请求时忽略结果
                if (isFinishing() || isDestroyed() || requestId != cloudRequestId) {
                    return;
                }
                if (records == null) {
                    // 查榜失败时用 Toast 短暂显示提示
                    Toast.makeText(this, "云端榜加载失败", Toast.LENGTH_SHORT).show();
                } else {
                    // 直接按服务端返回的顺序展示成绩
                    adapter.updateData(records);
                }
            });
        }).start();
    }

    /** 更新副标题，高亮当前难度。 */
    private void updateTabStyles() {
        // 在副标题显示当前难度和排名规则
        tvSubtitle.setText("云端排行榜 · 当前难度：" + currentDifficulty + " · 按得分从高到低排名");
        // 只高亮当前难度对应的标签
        setTabSelected(tabPeaceful, "PEACEFUL".equals(currentDifficulty));
        setTabSelected(tabEasy, "EASY".equals(currentDifficulty));
        setTabSelected(tabNormal, "NORMAL".equals(currentDifficulty));
        setTabSelected(tabHard, "HARD".equals(currentDifficulty));
    }

    // 按选中状态设置按钮背景和文字颜色
    private void setTabSelected(Button tab, boolean selected) {
        if (selected) {
            // 选中时使用高亮背景和白色文字
            tab.setBackgroundResource(R.drawable.bg_tab_selected);
            tab.setTextColor(Color.WHITE);
        } else {
            // 未选中时显示青色边框和浅色文字
            tab.setBackgroundResource(R.drawable.btn_outline_cyan);
            tab.setTextColor(0xFFCBD5E1);
        }
    }

    /** 用 AlertDialog 确认要删除的成绩。 */
    private void showDeleteRecordDialog(Record record) {
        new AlertDialog.Builder(this)
                // 显示待删除记录的玩家名和得分
                .setTitle("删除云端记录")
                .setMessage("确定删除玩家「" + record.getPlayerName()
                        + "」的记录吗？\n得分：" + record.getScore())
                // 确认后向服务端发送删除请求
                .setPositiveButton("删除", (dialog, which) -> deleteCloudRank(record))
                // 点击取消只关闭对话框，保留记录
                .setNegativeButton("取消", null)
                .show();
    }

    // 按记录 ID 删除云端成绩并刷新榜单
    private void deleteCloudRank(Record record) {
        // 记下删除时的难度，方便核对返回结果
        String difficulty = currentDifficulty;
        // 在子线程发送删除请求，避免阻塞界面
        new Thread(() -> {
            boolean deleted = CloudRankClient.deleteRank(record.getId());
            // 回到主线程，跳过已退出的页面
            runOnUiThread(() -> {
                if (isFinishing() || isDestroyed()) {
                    return;
                }
                // 仍在原难度时重新查询最新榜单
                if (difficulty.equals(currentDifficulty)) {
                    refreshRanks();
                }
                // 提示玩家云端记录的删除结果
                String message = deleted ? "云端记录已删除" : "云端删除失败，记录可能已不存在";
                Toast.makeText(this, message, Toast.LENGTH_SHORT).show();
            });
        }).start();
    }

    /** 确认玩家名后上传本局成绩。 */
    private void showSaveScoreDialog(int finalScore) {
        // 用 EditText 输入玩家名，留空时显示提示
        EditText etName = new EditText(this);
        etName.setHint("请输入玩家名（默认 Player）");
        // 自动填入上次联机使用的昵称
        etName.setText(getSharedPreferences("battle", MODE_PRIVATE).getString("player_name", ""));
        // 把输入光标移到玩家名末尾
        etName.setSelection(etName.length());

        // 用 AlertDialog 显示分数和玩家名输入框
        new AlertDialog.Builder(this)
                .setTitle("本局得分：" + finalScore)
                .setMessage("输入玩家名，上传到 " + currentDifficulty + " 云端排行榜：")
                .setView(etName)
                .setPositiveButton("保存", (dialog, which) -> {
                    // 去掉首尾空格，名字为空时用 Player
                    String name = etName.getText().toString().trim();
                    if (name.isEmpty()) {
                        name = "Player";
                    }
                    // 将本局成绩上传到当前难度的云端榜
                    Record record = new Record(name, finalScore);
                    uploadRank(currentDifficulty, record);
                })
                // 选择暂不保存时直接关闭对话框
                .setNegativeButton("暂不保存", null)
                .show();
    }

    // 上传本局成绩，刷新榜单并提示保存结果
    private void uploadRank(String difficulty, Record record) {
        // 在子线程上传，返回非负 ID 表示成功
        new Thread(() -> {
            boolean uploaded = CloudRankClient.uploadRank(difficulty, record) >= 0;
            // 回到主线程，跳过正在退出或已销毁的页面
            runOnUiThread(() -> {
                if (isFinishing() || isDestroyed()) {
                    return;
                }
                // 上传成功且难度未变时刷新云端榜
                if (uploaded && difficulty.equals(currentDifficulty)) {
                    refreshRanks();
                }
                // 用 Toast 提示本局成绩的上传结果
                String message = uploaded ? "成绩已上传至云端排行榜" : "云端上传失败，请检查网络";
                Toast.makeText(this, message, Toast.LENGTH_SHORT).show();
            });
        }).start();
    }

}
