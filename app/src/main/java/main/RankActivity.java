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

    // 定义用 Intent 传递难度和分数的键名
    public static final String EXTRA_DIFFICULTY = "extra_difficulty";
    public static final String EXTRA_SCORE = "extra_score";

    // 记录当前难度和榜单模式，默认显示云端榜
    private String currentDifficulty;
    private boolean isCloudMode = true;
    // 用递增的编号区分先后发出的查榜请求
    private int cloudRequestId;
    // 本地成绩由 DAO 读写，榜单由适配器显示
    private RecordDao recordDao;
    private RankAdapter adapter;

    // 保存副标题、模式按钮和难度标签的引用
    private TextView tvSubtitle;
    private Button btnModeCloud;
    private Button btnModeLocal;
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

        // 用 findViewById 找到副标题和切换按钮
        tvSubtitle = findViewById(R.id.tv_rank_subtitle);
        btnModeCloud = findViewById(R.id.btn_mode_cloud);
        btnModeLocal = findViewById(R.id.btn_mode_local);
        tabPeaceful = findViewById(R.id.tab_peaceful);
        tabEasy = findViewById(R.id.tab_easy);
        tabNormal = findViewById(R.id.tab_normal);
        tabHard = findViewById(R.id.tab_hard);

        // 找到榜单列表和空榜时的提示文字
        ListView lvRank = findViewById(R.id.lv_rank);
        TextView tvEmpty = findViewById(R.id.tv_empty);
        // setEmptyView 让列表为空时自动显示提示
        lvRank.setEmptyView(tvEmpty);

        // 按当前难度初始化本地榜的读写接口
        recordDao = new RankingListManager(this, currentDifficulty);
        // 用空列表初始化适配器，删除前弹窗确认
        adapter = new RankAdapter(this, Collections.emptyList(), this::showDeleteRecordDialog);
        // 为 ListView 绑定适配器，首次加载榜单
        lvRank.setAdapter(adapter);
        refreshRanks();

        // 点击模式按钮切换云端榜和本地榜
        btnModeCloud.setOnClickListener(v -> switchMode(true));
        btnModeLocal.setOnClickListener(v -> switchMode(false));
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

    // 切换云端榜或本地榜，重新加载数据
    private void switchMode(boolean cloud) {
        isCloudMode = cloud;
        refreshRanks();
    }

    /** 切换难度并刷新当前榜单。 */
    private void switchDifficulty(String difficulty) {
        // 重复点击当前难度时直接返回
        if (difficulty.equals(currentDifficulty)) {
            return;
        }
        // 先关闭原来读写本地成绩的 DAO
        if (recordDao != null) {
            recordDao.close();
        }
        // 按新难度创建本地榜 DAO，再刷新榜单
        currentDifficulty = difficulty;
        recordDao = new RankingListManager(this, currentDifficulty);
        refreshRanks();
    }

    // 根据当前模式加载本地榜或云端榜
    private void refreshRanks() {
        // 先更新副标题和按钮的选中状态
        updateTabStyles();
        // 本地模式直接从数据库读取成绩并显示
        if (!isCloudMode) {
            adapter.updateData(recordDao.getAllRecords());
            return;
        }

        // 清空旧榜，避免拿本地 ID 误删云端记录
        adapter.updateData(Collections.emptyList());
        // 记下本次查询的难度，分配新的请求编号
        String difficulty = currentDifficulty;
        int requestId = ++cloudRequestId;
        // 用 new Thread 在后台查榜，避免界面卡顿
        new Thread(() -> {
            List<Record> records = CloudRankClient.fetchRanks(difficulty);
            // 用 runOnUiThread 切回主线程
            runOnUiThread(() -> {
                // 页面退出、切榜或发起新查询后，忽略旧结果
                if (!isCurrentCloud(difficulty) || requestId != cloudRequestId) {
                    return;
                }
                if (records == null) {
                    // 查榜失败时用 Toast 短暂显示提示
                    Toast.makeText(this, "云端榜加载失败", Toast.LENGTH_SHORT).show();
                } else {
                    // 通过适配器把云端成绩显示到列表中
                    adapter.updateData(records);
                }
            });
        }).start();
    }

    // 确认页面未退出，且仍选中该难度的云端榜
    private boolean isCurrentCloud(String difficulty) {
        return !isFinishing() && !isDestroyed() && isCloudMode && currentDifficulty.equals(difficulty);
    }

    /** 更新副标题，高亮选中的榜单和难度。 */
    private void updateTabStyles() {
        // 在副标题显示当前难度和排名规则
        tvSubtitle.setText("当前难度：" + currentDifficulty + " · 按得分从高到低排名");
        // 根据榜单模式高亮对应的按钮
        setTabSelected(btnModeCloud, isCloudMode);
        setTabSelected(btnModeLocal, !isCloudMode);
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
                // 显示榜单类型、玩家名和得分
                .setTitle(isCloudMode ? "删除云端记录" : "删除本地记录")
                .setMessage("确定删除玩家「" + record.getPlayerName()
                        + "」的记录吗？\n得分：" + record.getScore())
                // 确认删除后，只操作当前选中的榜单
                .setPositiveButton("删除", (dialog, which) -> {
                    if (isCloudMode) {
                        // 云端榜按服务器分配的 ID 删除
                        deleteCloudRank(record.getId());
                    } else {
                        // 本地榜按本地 ID 删除，再重新读取列表
                        recordDao.deleteRecord(record.getId());
                        adapter.updateData(recordDao.getAllRecords());
                    }
                })
                // 点击取消只关闭对话框，保留记录
                .setNegativeButton("取消", null)
                .show();
    }

    // 按记录 ID 删除云端成绩并刷新榜单
    private void deleteCloudRank(long id) {
        // 记下删除时的难度，方便核对返回结果
        String difficulty = currentDifficulty;
        // 在子线程发送删除请求，避免阻塞界面
        new Thread(() -> {
            boolean deleted = CloudRankClient.deleteRank(id);
            // 回到主线程，确认仍在原来的云端榜
            runOnUiThread(() -> {
                if (!isCurrentCloud(difficulty)) {
                    return;
                }
                if (!deleted) {
                    // 删除失败时用 Toast 提示记录可能已不存在
                    Toast.makeText(this, "云端删除失败，记录可能已不存在", Toast.LENGTH_SHORT).show();
                }
                // 无论删除是否成功，都重新查询云端榜
                refreshRanks();
            });
        }).start();
    }

    /** 弹出保存对话框，先存本地再上传云端。 */
    private void showSaveScoreDialog(int finalScore) {
        // 用 EditText 输入玩家名，留空时显示提示
        EditText etName = new EditText(this);
        etName.setHint("请输入玩家名（默认 Player）");
        // 从 SharedPreferences 读出玩家名
        etName.setText(getSharedPreferences("battle", MODE_PRIVATE).getString("player_name", ""));
        // 把输入光标移到玩家名末尾
        etName.setSelection(etName.length());

        // 用 AlertDialog 显示分数和玩家名输入框
        new AlertDialog.Builder(this)
                .setTitle("本局得分：" + finalScore)
                .setMessage("输入玩家名保存到 " + currentDifficulty + " 本地榜和云端榜：")
                .setView(etName)
                .setPositiveButton("保存", (dialog, which) -> {
                    // 去掉首尾空格，名字为空时用 Player
                    String name = etName.getText().toString().trim();
                    if (name.isEmpty()) {
                        name = "Player";
                    }
                    // 用玩家名和分数创建记录，先写入本地榜
                    Record record = new Record(name, finalScore);
                    recordDao.addRecord(record);
                    // 把同一条成绩上传到当前难度的云端榜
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
                // 难度未变时，本地榜直接刷新，云端榜上传成功才刷新
                if (difficulty.equals(currentDifficulty) && (uploaded || !isCloudMode)) {
                    refreshRanks();
                }
                // 用 Toast 告知玩家成绩保存到了哪里
                String message = uploaded ? "成绩已保存到本地和云端" : "成绩已保存到本地，云端上传失败";
                Toast.makeText(this, message, Toast.LENGTH_SHORT).show();
            });
        }).start();
    }

    // 页面销毁时关闭本地榜 DAO，释放资源
    @Override
    protected void onDestroy() {
        super.onDestroy();
        if (recordDao != null) {
            recordDao.close();
        }
    }
}
