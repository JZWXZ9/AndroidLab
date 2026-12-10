package net;

import android.util.Log;

import java.io.BufferedReader;
import java.io.BufferedWriter;
import java.io.IOException;
import java.io.InputStreamReader;
import java.io.OutputStreamWriter;
import java.io.PrintWriter;
import java.net.InetSocketAddress;
import java.net.Socket;
import java.nio.charset.StandardCharsets;
import java.util.concurrent.atomic.AtomicBoolean;
import java.util.concurrent.atomic.AtomicInteger;

//这是客户端类，用来发布己方分数，接收对方分数。采用单例模式，方便同步己方分数，也使对方分数唯一
public final class ScoreSyncClient {

    private static final String TAG = "ScoreSyncClient";
    private static final ScoreSyncClient INSTANCE = new ScoreSyncClient();

    private String ipAddress = "120.24.49.132";

    private int port = 8888;

    public static ScoreSyncClient get() {
        return INSTANCE;
    }

    public interface Listener {
        void onRemoteScore(int score);

        /** 收到对方分数。注意回调在网络线程，更新 UI 请自行 runOnUiThread。 */
        void onDisconnected(String reason);
    }

    private final AtomicBoolean running = new AtomicBoolean(false);
    private final AtomicInteger pending = new AtomicInteger(-1);   // -1 表示没有待发送
    private final Object writeLock = new Object();

    private volatile Socket socket;
    private volatile PrintWriter out;
    private volatile int remoteScore = -1;
    private volatile Listener listener;

    private ScoreSyncClient() {
    }

    public void setListener(Listener listener) {
        this.listener = listener;
    }

    /** 连接服务器。耗时操作都在后台线程，主线程调用安全；重复调用幂等。 */
    public void connect() {
        if (!running.compareAndSet(false, true)) {
            return;
        }
        remoteScore = -1;
        new Thread(() -> runSession(), "score-sync").start();
    }

    //连接线程，连接成功后开启写线程，本身变为读线程
    private void runSession() {
        try {
            Socket s = new Socket();
            s.connect(new InetSocketAddress(ipAddress,port), 3000);
            socket = s;

            BufferedReader in = new BufferedReader(
                    new InputStreamReader(s.getInputStream(), StandardCharsets.UTF_8));
            out = new PrintWriter(new BufferedWriter(
                    new OutputStreamWriter(s.getOutputStream(), StandardCharsets.UTF_8)), true);

            new Thread(this::runWriter, "score-sync-writer").start();

            String line;
            while (running.get() && (line = in.readLine()) != null) {
                handleLine(line);
            }
            shutdown("服务器关闭连接");
        } catch (IOException e) {
            Log.w(TAG, "连接失败: " + e.getMessage());
            shutdown(e.getMessage() == null ? "连接失败" : e.getMessage());
        }
    }

    /** 写线程：等到有分可发再发，等待期间不占 CPU。 */
    private void runWriter() {
        try {
            while (running.get()) {
                int score;
                synchronized (writeLock) {
                    while (running.get() && pending.get() < 0) {
                        writeLock.wait();
                    }
                    if (!running.get()) {
                        return;
                    }
                    score = pending.getAndSet(-1);
                }
                PrintWriter w = out;
                if (w != null) {
                    w.println("SCORE " + score);
                }
            }
        } catch (InterruptedException e) {
            Thread.currentThread().interrupt();
        }
    }


    //读线程
    private void handleLine(String line) {
        if (line.startsWith("SCORE ")) {
            try {
                remoteScore = Integer.parseInt(line.substring("SCORE ".length()).trim());
            } catch (NumberFormatException ignored) {
                // 脏数据直接忽略，不让协议问题影响游戏
            }
            Listener l = listener;
            if (l != null) {
                l.onRemoteScore(remoteScore);
            }
        }
    }

    /** 游戏线程在分数变化时调用；两次原子操作，永不阻塞。 */
    public void publishScore(int score) {
        pending.set(score);
        synchronized (writeLock) {
            writeLock.notifyAll(); //唤醒写线程
        }
    }

    public int getRemoteScore() {
        return remoteScore;
    }

    public void resetRemote() {
        remoteScore = -1;
    }

    public void disconnect() {
        shutdown("本地主动断开");
    }

    private void shutdown(String reason) {
        if (!running.getAndSet(false)) {
            return;
        }
        // "最后一条必达"：断开前把没发出去的最终分数补发一次。
        PrintWriter w = out;
        int last = pending.getAndSet(-1);
        if (w != null && last >= 0) {
            w.println("SCORE " + last);
            w.flush();
        }
        Socket s = socket;
        socket = null;
        out = null;
        if (s != null) {
            try {
                s.close();
            } catch (IOException ignored) {
            }
        }
        synchronized (writeLock) {
            writeLock.notifyAll();
        }
        Listener l = listener;
        if (l != null) {
            l.onDisconnected(reason);
        }
    }
}
