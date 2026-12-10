package main;

import android.app.Activity;
import android.app.AlertDialog;
import android.content.Intent;
import android.content.SharedPreferences;
import android.os.Bundle;
import android.os.Handler;
import android.os.Looper;
import android.os.Message;
import android.widget.EditText;
import android.widget.Toast;

import net.BattleClient;

import game.BaseGame;
import game.EasyGame;
import game.HardGame;
import game.NormalGame;
import game.PeacefulGame;

/**
 * 游戏主界面 Activity：负责难度实例化、主线程 Handler 收结算、
 * 以及按 PROTOCOL.md 完成 JOIN → WAITING/START → SCORE/DEAD → GAME_OVER → QUIT。
 */
public class GameActivity extends Activity {

    private static final String PREFS_NAME = "battle";
    private static final String KEY_PLAYER_NAME = "player_name";
    private static final String DEFAULT_PLAYER_NAME = "Player";

    private String difficulty;
    private boolean musicEnabled = true;
    private BaseGame game;
    private String playerName = DEFAULT_PLAYER_NAME;

    /** 本机英雄机已阵亡（DEAD 已上报，等待服务端结算）。 */
    private boolean isDead;
    /** 结算框已经弹出，之后的网络事件不再处理。 */
    private boolean resultShown;

    private AlertDialog waitingDialog;
    private int pendingFinalScore = -1;

    /** BaseGame 子线程发来的本机阵亡消息，切回主线程处理。 */
    private final Handler mHandler = new Handler(Looper.getMainLooper()) {
        @Override
        public void handleMessage(Message msg) {
            if (msg.what != BaseGame.MSG_GAME_OVER || isDead || resultShown) {
                return;
            }
            isDead = true;
            pendingFinalScore = msg.arg1;

            BattleClient client = BattleClient.get();
            if (client.isInRoom()) {
                boolean opponentAlreadyDead = client.isOpponentDead();
                client.reportDead(pendingFinalScore);
                if (!opponentAlreadyDead) {
                    showWaitingDialog();
                }
                // 对手已阵亡时服务端会立即回 GAME_OVER，直接等结算框即可。
            } else {
                client.quit();          // 若还在匹配队列，按协议离队并关闭连接
                showLocalGameOver(pendingFinalScore);
            }
        }
    };

    /** BattleClient 回调都在网络线程，统一 runOnUiThread 回主线程。 */
    private final BattleClient.Listener battleListener = new BattleClient.Listener() {

        @Override
        public void onWaiting(String message) {
            runOnUiThread(() -> toast(message.isEmpty() ? "已加入匹配队列，等待对手..." : message));
        }

        @Override
        public void onStart(int roomId, String yourName, String opponentName) {
            runOnUiThread(() -> toast("对战开始：你 " + yourName
                    + " vs " + opponentName + "（房间 " + roomId + "）"));
        }

        @Override
        public void onOpponentDead(int score) {
            runOnUiThread(() -> toast("对手已阵亡（" + score + " 分），你可以继续刷新分数"));
        }

        @Override
        public void onGameOver(int yourScore, int opponentScore, String result, String reason) {
            runOnUiThread(() -> finishBattle(yourScore, opponentScore, result, reason));
        }

        @Override
        public void onDisconnected(String reason) {
            runOnUiThread(() -> {
                if (resultShown) {
                    return;
                }
                if (isDead) {
                    dismissWaitingDialog();
                    showLocalGameOver(pendingFinalScore);
                    return;
                }
                toast("对战连接断开：" + reason);
            });
        }
    };

    @Override
    protected void onCreate(Bundle savedInstanceState) {
        super.onCreate(savedInstanceState);
        difficulty = getIntent().getStringExtra(MainActivity.EXTRA_DIFFICULTY);
        if (difficulty == null) {
            difficulty = "EASY";
        }
        musicEnabled = getIntent().getBooleanExtra(MainActivity.EXTRA_MUSIC, true);

        game = createGame(difficulty);
        game.setGameHandler(mHandler);

        BattleClient.get().setListener(battleListener);

        playerName = loadPlayerName();
        promptPlayerName();
    }

    /** 按难度实例化游戏视图；此时还没 setContentView，SurfaceView 不会开始跑。 */
    private BaseGame createGame(String difficulty) {
        if ("PEACEFUL".equals(difficulty)) {
            return new PeacefulGame(this);
        }
        if ("NORMAL".equals(difficulty)) {
            return new NormalGame(this);
        }
        if ("HARD".equals(difficulty)) {
            return new HardGame(this);
        }
        return new EasyGame(this);
    }

    /** 进房前先问昵称：填了就开始匹配，留空或选单机就只打本地。 */
    private void promptPlayerName() {
        EditText input = new EditText(this);
        input.setSingleLine(true);
        input.setHint("昵称，例如 Pilot A");
        input.setText(playerName);
        input.setSelection(input.getText().length());

        new AlertDialog.Builder(this)
                .setTitle("联机对战")
                .setMessage("输入昵称加入匹配队列，与对手实时比拼分数。")
                .setView(input)
                .setCancelable(false)
                .setPositiveButton("开始匹配", (dialog, which) -> {
                    String name = input.getText().toString().trim();
                    if (name.isEmpty()) {
                        name = DEFAULT_PLAYER_NAME;   // 协议要求非空白
                    }
                    playerName = name;
                    savePlayerName(name);
                    startGame();
                    BattleClient.get().join(name);
                })
                .setNegativeButton("单机游戏", (dialog, which) -> startGame())
                .show();
    }

    private void startGame() {
        setContentView(game);
        game.setMusicEnabled(musicEnabled);
    }

    /** 本机阵亡但对手还活着：挂一个等待框，可随时退出对战。 */
    private void showWaitingDialog() {
        if (resultShown || isFinishing()) {
            return;
        }
        dismissWaitingDialog();
        waitingDialog = new AlertDialog.Builder(this)
                .setTitle("你已阵亡")
                .setMessage("本局得分：" + pendingFinalScore + "\n等待对手阵亡后结算…")
                .setCancelable(false)
                .setPositiveButton("退出对战", (dialog, which) -> {
                    BattleClient.get().quit();
                    finish();
                })
                .show();
    }

    /** 服务端 GAME_OVER 到达后的正式结算框。 */
    private void finishBattle(int yourScore, int opponentScore, String result, String reason) {
        if (resultShown || isFinishing()) {
            return;
        }
        resultShown = true;
        dismissWaitingDialog();
        if (game != null) {
            game.stopGame();
        }
        new AlertDialog.Builder(this)
                .setTitle("对战结算")
                .setMessage("结果：" + resultText(result)
                        + "\n原因：" + reasonText(reason)
                        + "\n你的得分：" + yourScore
                        + "\n对手得分：" + opponentScore)
                .setCancelable(false)
                .setPositiveButton("保存并查看排行榜", (dialog, which) -> {
                    Intent intent = new Intent(this, RankActivity.class);
                    intent.putExtra(RankActivity.EXTRA_DIFFICULTY, difficulty);
                    intent.putExtra(RankActivity.EXTRA_SCORE, yourScore);
                    startActivity(intent);
                    finish();
                })
                .setNegativeButton("返回主菜单", (dialog, which) -> finish())
                .show();
    }

    /** 单机或未入房时的本地结算，保持原有交互。 */
    private void showLocalGameOver(int finalScore) {
        if (resultShown || isFinishing()) {
            return;
        }
        resultShown = true;
        dismissWaitingDialog();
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

    private void dismissWaitingDialog() {
        if (waitingDialog != null && waitingDialog.isShowing()) {
            waitingDialog.dismiss();
        }
        waitingDialog = null;
    }

    private static String resultText(String result) {
        if ("WIN".equals(result)) {
            return "胜利";
        }
        if ("LOSE".equals(result)) {
            return "失败";
        }
        if ("DRAW".equals(result)) {
            return "平局";
        }
        return result;
    }

    private static String reasonText(String reason) {
        if ("BOTH_DEAD".equals(reason)) {
            return "双方阵亡";
        }
        if ("OPPONENT_DISCONNECTED".equals(reason)) {
            return "对手掉线";
        }
        return reason;
    }

    private void toast(String text) {
        if (isFinishing() || isDestroyed()) {
            return;
        }
        Toast.makeText(this, text, Toast.LENGTH_SHORT).show();
    }

    private String loadPlayerName() {
        SharedPreferences prefs = getSharedPreferences(PREFS_NAME, MODE_PRIVATE);
        String name = prefs.getString(KEY_PLAYER_NAME, DEFAULT_PLAYER_NAME);
        return name == null || name.trim().isEmpty() ? DEFAULT_PLAYER_NAME : name;
    }

    private void savePlayerName(String name) {
        getSharedPreferences(PREFS_NAME, MODE_PRIVATE)
                .edit()
                .putString(KEY_PLAYER_NAME, name)
                .apply();
    }

    @Override
    protected void onDestroy() {
        super.onDestroy();
        mHandler.removeCallbacksAndMessages(null);
        dismissWaitingDialog();
        BattleClient.get().setListener(null);
        // 主动退出：发 QUIT 并关闭连接，服务端据此判对手获胜、释放房间。
        BattleClient.get().quit();
    }
}