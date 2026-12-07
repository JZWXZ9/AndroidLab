package main;

import android.app.Activity;
import android.app.AlertDialog;
import android.content.Intent;
import android.os.Bundle;
import android.os.Handler;
import android.os.Looper;
import android.os.Message;
import android.widget.Toast;

import net.ScoreSyncClient;

import game.BaseGame;
import game.EasyGame;
import game.HardGame;
import game.NormalGame;
import game.PeacefulGame;

/**
 * 游戏主界面 Activity（运行在 Android UI 主线程）。
 * 职责：
 * 1. 从 Intent 读取主菜单传入的难度参数，实例化对应的 BaseGame 子类并全屏显示；
 * 2. 提供主线程 Handler 接收 BaseGame 子线程发来的游戏结束消息，弹出得分框并返回主菜单。
 */
public class GameActivity extends Activity {

    private String difficulty;
    private boolean isGameOver = false;

    private static final String SERVER_HOST = "10.0.2.2";
    private static final int SERVER_PORT = 8888;

    /**
     * 主线程 Handler（对照 Lab 3 课件知识点 3）：
     * BaseGame 跑在独立子线程里，不能直接弹 AlertDialog 或调 finish()，
     * 由子线程调用 mHandler.sendMessage() 把结束消息投递回主线程，在这里更新 UI。
     */
    private final Handler mHandler = new Handler(Looper.getMainLooper()) {
        @Override
        public void handleMessage(Message msg) {
            if (msg.what == BaseGame.MSG_GAME_OVER && !isGameOver) {
                isGameOver = true;
                int finalScore = msg.arg1;
                showGameOverDialog(finalScore);
            }
        }
    };

    @Override
    protected void onCreate(Bundle savedInstanceState) {
        super.onCreate(savedInstanceState);

        // 1. 取出 MainActivity 通过 Intent 传过来的难度参数
        difficulty = getIntent().getStringExtra(MainActivity.EXTRA_DIFFICULTY);
        if (difficulty == null) {
            difficulty = "EASY";
        }

        // 2. 按选择的难度实例化对应的游戏场景（常量放前面 equals 避免空指针）
        BaseGame game;
        if ("PEACEFUL".equals(difficulty)) {
            game = new PeacefulGame(this);
        } else if ("NORMAL".equals(difficulty)) {
            game = new NormalGame(this);
        } else if ("HARD".equals(difficulty)) {
            game = new HardGame(this);
        } else {
            game = new EasyGame(this);
        }

        // 3. 把主线程 Handler 交给游戏视图，再将其设为整个页面的内容
        game.setGameHandler(mHandler);
        // 在游戏线程启动前应用音效设置，静音入场时不会短暂播放背景音乐。
        game.setMusicEnabled(getIntent().getBooleanExtra(MainActivity.EXTRA_MUSIC, true));
        setContentView(game);

        ScoreSyncClient.get().setListener(new ScoreSyncClient.Listener() {
            @Override
            public void onRemoteScore(int score) {
                // 画面上已经由 render() 直接读 volatile，这里通常不需要做事
            }

            @Override
            public void onDisconnected(String reason) {
                runOnUiThread(() -> {
                    if (!isFinishing() && !isDestroyed()) {
                        Toast.makeText(GameActivity.this, "对手连接断开：" + reason, Toast.LENGTH_SHORT).show();
                    }
                });
            }
        });

        ScoreSyncClient.get().connect(SERVER_HOST, SERVER_PORT);
        ScoreSyncClient.get().publishScore(0);   // 进场先报 0，对方立刻能看到你在玩
    }

    /**
     * 在主线程弹出本局结算对话框：支持带分跳转排行榜入榜，或直接返回主菜单。
     */
    private void showGameOverDialog(int finalScore) {
        if (isFinishing()) {
            return;
        }
        new AlertDialog.Builder(this)
                .setTitle("游戏结束")
                .setMessage("当前难度：" + difficulty + "\n本局得分：" + finalScore)
                .setCancelable(false)
                .setPositiveButton("保存并查看排行榜", (dialog, which) -> {
                    Intent intent = new Intent(this, RankActivity.class);
                    intent.putExtra(RankActivity.EXTRA_DIFFICULTY, difficulty);
                    intent.putExtra(RankActivity.EXTRA_SCORE, finalScore);
                    startActivity(intent);
                    finish();
                })
                .setNegativeButton("返回主菜单", (dialog, which) -> finish())
                .show();
    }

    @Override
    protected void onDestroy() {
        super.onDestroy();
        mHandler.removeCallbacksAndMessages(null);
        ScoreSyncClient.get().setListener(null);
        ScoreSyncClient.get().disconnect();
    }
}
