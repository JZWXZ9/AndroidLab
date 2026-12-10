package net;

import android.util.Log;

import org.json.JSONException;
import org.json.JSONObject;

import java.io.BufferedReader;
import java.io.BufferedWriter;
import java.io.IOException;
import java.io.InputStreamReader;
import java.io.OutputStreamWriter;
import java.net.InetSocketAddress;
import java.net.Socket;
import java.nio.charset.StandardCharsets;
import java.util.concurrent.BlockingQueue;
import java.util.concurrent.LinkedBlockingQueue;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.atomic.AtomicBoolean;

/**
 * TCP 对战客户端（PROTOCOL.md 的「TCP 对战 · 8888」章节）。
 *
 * 协议要点：
 * 1. 长连接、UTF-8、一行一个 JSON 对象，每帧以 LF 结尾并立即 flush；
 * 2. 连上后发 JOIN，先收 WAITING，配对成功收 START；
 * 3. 上报 SCORE 时对手收到 OPPONENT_SCORE，上报 DEAD 时对手收到 OPPONENT_DEAD；
 * 4. 双方都阵亡后各自收到 GAME_OVER；主动退出发 QUIT，或直接关闭 Socket。
 *
 * 线程模型：读、写各一条后台线程；游戏线程只往发送队列投递报文，永不阻塞；
 * 回调发生在网络读线程，更新 UI 要自行切回主线程。
 */
public final class BattleClient {

    private static final String TAG = "BattleClient";

    /** PROTOCOL.md 的联调地址：服务端本机 / 模拟器宿主机 / 公网。 */
    public static final String HOST_LOCAL = "127.0.0.1";
    public static final String HOST_EMULATOR = "10.0.2.2";
    public static final String HOST_PUBLIC = "120.24.49.132";
    public static final int PORT = 8888;

    private static final int CONNECT_TIMEOUT_MS = 3000;
    private static final int POLL_TIMEOUT_MS = 500;

    private static final BattleClient INSTANCE = new BattleClient();

    /** 所有回调都在网络读线程上触发。 */
    public interface Listener {

        /** 已入队：{"type":"WAITING","message":"..."}。 */
        default void onWaiting(String message) {
        }

        /** 配对成功：{"type":"START","roomId":1,"yourName":"...","opponentName":"..."}。 */
        default void onStart(int roomId, String yourName, String opponentName) {
        }

        /** 对手实时分数。HUD 也可直接读 getRemoteScore()，这里只用于提示。 */
        default void onOpponentScore(int score) {
        }

        /** 对手阵亡，分数已冻结。 */
        default void onOpponentDead(int score) {
        }

        /** 结算：result 为 WIN / LOSE / DRAW，reason 为 BOTH_DEAD / OPPONENT_DISCONNECTED。 */
        default void onGameOver(int yourScore, int opponentScore, String result, String reason) {
        }

        /** 连接断开（连接失败、服务器关闭、对局中掉线）。本地主动退出不会回调。 */
        default void onDisconnected(String reason) {
        }
    }

    /** 服务器地址，可换成 HOST_PUBLIC 走公网联调。 */
    private volatile String host = HOST_EMULATOR;
    private volatile int port = PORT;

    private volatile String playerName = "";
    private volatile String opponentName = "";
    private volatile int roomId = -1;
    private volatile int remoteScore = -1;
    private volatile boolean opponentDead;
    private volatile boolean inRoom;
    private volatile boolean waiting;
    private volatile Listener listener;

    private final AtomicBoolean running = new AtomicBoolean(false);
    private final BlockingQueue<String> outbox = new LinkedBlockingQueue<>();
    private final Object writeLock = new Object();

    private volatile Socket socket;
    private volatile BufferedWriter out;

    private BattleClient() {
    }

    public static BattleClient get() {
        return INSTANCE;
    }

    /** 切换联调服务器；只影响下一次连接。 */
    public void setServer(String host, int port) {
        if (running.get()) {
            return;
        }
        if (host != null && !host.trim().isEmpty()) {
            this.host = host.trim();
        }
        if (port > 0 && port <= 65535) {
            this.port = port;
        }
    }

    public void setListener(Listener listener) {
        this.listener = listener;
    }

    // ------------------------------------------------------------------
    // 对外动作
    // ------------------------------------------------------------------

    /**
     * 建立连接并发送 {"type":"JOIN","name":"..."}。name 按协议要求必须是非空白字符串。
     * 主线程调用安全：连接与收发都在后台线程完成。
     */
    public void join(String name) {
        String n = name == null ? "" : name.trim();
        if (n.isEmpty()) {
            return;
        }
        playerName = n;
        if (running.compareAndSet(false, true)) {
            resetSessionState();
            new Thread(this::runSession, "battle-connect").start();
        }
        // 连接尚未建立时先进队列，写线程连上后会立即补发。
        sendFrame("{\"type\":\"JOIN\",\"name\":" + quote(n) + "}");
    }

    /** 上报当前总分。未入房时服务端会忽略，本地直接省掉。 */
    public void reportScore(int score) {
        if (!inRoom) {
            return;
        }
        sendFrame("{\"type\":\"SCORE\",\"score\":" + score + "}");
    }

    /** 上报阵亡与最终总分；之后分数冻结，不再上报 SCORE。 */
    public void reportDead(int score) {
        if (!inRoom) {
            return;
        }
        inRoom = false;
        sendFrame("{\"type\":\"DEAD\",\"score\":" + score + "}");
    }

    /** 主动退出：先发 QUIT，再关闭连接。 */
    public void quit() {
        writeDirectly("{\"type\":\"QUIT\"}");
        shutdown("本地退出对战", true);
    }

    /** 只关闭连接（不发 QUIT）。服务端按「主动关闭 Socket」做同样的离场处理。 */
    public void disconnect() {
        shutdown("本地关闭连接", true);
    }

    // ------------------------------------------------------------------
    // 状态查询（供 HUD / Activity 使用）
    // ------------------------------------------------------------------

    public int getRemoteScore() {
        return remoteScore;
    }

    public String getOpponentName() {
        return opponentName;
    }

    public String getPlayerName() {
        return playerName;
    }

    public int getRoomId() {
        return roomId;
    }

    public boolean isInRoom() {
        return inRoom;
    }

    public boolean isWaiting() {
        return waiting;
    }

    public boolean isOpponentDead() {
        return opponentDead;
    }

    // ------------------------------------------------------------------
    // 连接与收发
    // ------------------------------------------------------------------

    private void resetSessionState() {
        roomId = -1;
        remoteScore = -1;
        opponentName = "";
        opponentDead = false;
        inRoom = false;
        waiting = false;
    }

    /** 连接线程：握手后自己转成读线程，另起一条写线程。 */
    private void runSession() {
        Socket s = new Socket();
        try {
            s.connect(new InetSocketAddress(host, port), CONNECT_TIMEOUT_MS);
            s.setTcpNoDelay(true);
            socket = s;
            out = new BufferedWriter(new OutputStreamWriter(
                    s.getOutputStream(), StandardCharsets.UTF_8));
            BufferedReader in = new BufferedReader(new InputStreamReader(
                    s.getInputStream(), StandardCharsets.UTF_8));

            new Thread(this::runWriter, "battle-writer").start();

            String line;
            while (running.get() && (line = in.readLine()) != null) {
                dispatch(line);
            }
            shutdown("服务器关闭连接", false);
        } catch (IOException e) {
            Log.w(TAG, "对战连接异常: " + e.getMessage());
            try {
                s.close();
            } catch (IOException ignored) {
                // 已经断开，忽略。
            }
            shutdown(e.getMessage() == null ? "连接失败" : e.getMessage(), false);
        }
    }

    /** 写线程：从队列取报文，写入一行并立即 flush。 */
    private void runWriter() {
        try {
            while (running.get()) {
                String frame = outbox.poll(POLL_TIMEOUT_MS, TimeUnit.MILLISECONDS);
                if (frame == null) {
                    continue;
                }
                synchronized (writeLock) {
                    BufferedWriter w = out;
                    if (w == null) {
                        break;
                    }
                    w.write(frame);
                    w.write('\n');
                    w.flush();
                }
            }
        } catch (InterruptedException e) {
            Thread.currentThread().interrupt();
        } catch (IOException e) {
            Log.w(TAG, "对战报文发送失败: " + e.getMessage());
            shutdown("发送失败", false);
        }
    }

    /** quit() 用：直接写一帧，保证 QUIT 在关闭 Socket 之前落到内核缓冲区。 */
    private void writeDirectly(String frame) {
        BufferedWriter w = out;
        if (w == null) {
            return;
        }
        synchronized (writeLock) {
            try {
                w.write(frame);
                w.write('\n');
                w.flush();
            } catch (IOException ignored) {
                // 连接已断，服务端同样按离场处理。
            }
        }
    }

    private void sendFrame(String frame) {
        if (frame != null) {
            outbox.offer(frame);
        }
    }

    private void shutdown(String reason, boolean local) {
        if (!running.getAndSet(false)) {
            return;
        }
        Socket s = socket;
        socket = null;
        out = null;
        inRoom = false;
        waiting = false;
        outbox.clear();
        if (s != null) {
            try {
                s.close();
            } catch (IOException ignored) {
                // 关闭失败不影响离场。
            }
        }
        Listener l = listener;
        if (!local && l != null) {
            l.onDisconnected(reason);
        }
    }

    // ------------------------------------------------------------------
    // 收帧：一行一个 JSON 对象
    // ------------------------------------------------------------------

    private void dispatch(String line) {
        String text = line.trim();
        if (text.isEmpty()) {
            return;
        }
        JSONObject msg;
        try {
            msg = new JSONObject(text);
        } catch (JSONException e) {
            return;                     // 非法帧直接忽略
        }
        try {
            handleFrame(msg);
        } catch (RuntimeException e) {
            Log.e(TAG, "对战报文处理异常", e);
        }
    }

    private void handleFrame(JSONObject msg) {
        String type = msg.optString("type", "");
        Listener l = listener;
        switch (type) {
            case "WAITING": {
                waiting = true;
                if (l != null) {
                    l.onWaiting(msg.optString("message", ""));
                }
                break;
            }
            case "START": {
                roomId = msg.optInt("roomId", -1);
                playerName = msg.optString("yourName", playerName);
                opponentName = msg.optString("opponentName", "");
                remoteScore = -1;
                opponentDead = false;
                waiting = false;
                inRoom = true;
                if (l != null) {
                    l.onStart(roomId, playerName, opponentName);
                }
                break;
            }
            case "OPPONENT_SCORE": {
                remoteScore = msg.optInt("score", remoteScore);
                if (l != null) {
                    l.onOpponentScore(remoteScore);
                }
                break;
            }
            case "OPPONENT_DEAD": {
                remoteScore = msg.optInt("score", remoteScore);
                opponentDead = true;
                if (l != null) {
                    l.onOpponentDead(remoteScore);
                }
                break;
            }
            case "GAME_OVER": {
                int yourScore = msg.optInt("yourScore", 0);
                int opponentScore = msg.optInt("opponentScore", 0);
                String result = msg.optString("result", "");
                String reason = msg.optString("reason", "");
                // 结算后房间释放，连接仍在线的玩家可再次 JOIN。
                inRoom = false;
                waiting = false;
                opponentDead = false;
                roomId = -1;
                if (l != null) {
                    l.onGameOver(yourScore, opponentScore, result, reason);
                }
                break;
            }
            default: {
                break;                  // 未知类型忽略
            }
        }
    }

    // ------------------------------------------------------------------
    // JSON 编码（只用手写字段，解析交给 org.json）
    // ------------------------------------------------------------------

    /** 把字符串包成合法的 JSON 字符串字面量。 */
    private static String quote(String raw) {
        StringBuilder sb = new StringBuilder(raw.length() + 2);
        sb.append('"');
        for (int i = 0; i < raw.length(); i++) {
            char c = raw.charAt(i);
            switch (c) {
                case '"':
                    sb.append("\\\"");
                    break;
                case '\\':
                    sb.append("\\\\");
                    break;
                case '\n':
                    sb.append("\\n");
                    break;
                case '\r':
                    sb.append("\\r");
                    break;
                case '\t':
                    sb.append("\\t");
                    break;
                default:
                    if (c < 0x20) {
                        sb.append(String.format("\\u%04x", (int) c));
                    } else {
                        sb.append(c);
                    }
            }
        }
        return sb.append('"').toString();
    }
}