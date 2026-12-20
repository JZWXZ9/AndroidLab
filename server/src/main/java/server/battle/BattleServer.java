package server.battle;

import java.io.Closeable;
import java.io.IOException;
import java.net.ServerSocket;
import java.net.Socket;
import java.util.HashSet;
import java.util.Map;
import java.util.Set;

import server.protocol.JsonUtil;

/** 大厅接收玩家连接，把配对的玩家送进房间。 */
public final class BattleServer implements AutoCloseable {
    // 用专门的线程监听新连接
    private final ServerSocket listener;
    private final Thread acceptThread = new Thread(this::acceptPlayers, "battle-accept");
    private final Set<Socket> sockets = new HashSet<>();
    // 记录等待匹配的玩家和下一个房间号
    private Session waiting;
    private int nextRoomId = 1;

    /** 用 ServerSocket 监听指定端口。 */
    public BattleServer(int port) throws IOException {
        // 端口号为 0 时由系统分配可用端口
        listener = new ServerSocket(port);
    }

    /** 加锁启动负责接收新连接的线程。 */
    public synchronized void start() {
        // 监听仍开启且线程处于新建状态时才启动
        if (!listener.isClosed() && acceptThread.getState() == Thread.State.NEW) {
            acceptThread.start();
        }
    }

    /** 返回对战服务实际监听的端口。 */
    public int port() {
        return listener.getLocalPort();
    }

    /** 循环接收连接，给每名玩家分配独立线程。 */
    private void acceptPlayers() {
        try {
            while (!listener.isClosed()) {
                // accept 阻塞等待新连接并返回 Socket
                Socket socket = listener.accept();
                // synchronized 防止接入和停服冲突
                synchronized (this) {
                    // 若服务已停止，立即关闭刚接入的连接
                    if (listener.isClosed()) {
                        socket.close();
                        return;
                    }
                    // 把连接放进集合，方便停服时统一关闭
                    sockets.add(socket);
                    // 新建线程，专门处理这名玩家的消息
                    new Thread(() -> serve(socket), "battle-player").start();
                }
            }
        } catch (IOException e) {
            // 接收连接出错时关闭对战服务
            close();
        }
    }

    /** 处理大厅消息，配对后把消息交给房间。 */
    private void serve(Socket socket) {
        // 退出 try 代码块时自动关闭连接
        try (socket) {
            // 为这条连接建立玩家会话
            PlayerConn player = new PlayerConn(socket);
            Session session = new Session(player);
            // 先读第一条消息，再进入处理循环
            String line = player.readLine();
            while (true) {
                String type = null;
                String name = null;
                // 从 JSON 中读取消息类型和玩家名
                if (line != null) {
                    try {
                        Map<String, Object> frame = JsonUtil.parse(line);
                        type = JsonUtil.string(frame, "type");
                        name = JsonUtil.string(frame, "name");
                    } catch (IllegalArgumentException ignored) {
                        // 大厅忽略格式错误的消息
                    }
                }
                // 断开连接或发送 QUIT 都算离开
                boolean leaving = line == null || "QUIT".equals(type);
                BattleRoom room;
                boolean queued;
                // 加锁查看玩家所在房间和排队状态
                synchronized (this) {
                    room = session.room;
                    queued = waiting == session;
                    // 正在等候的玩家离开时取消排队
                    if (leaving && queued) {
                        waiting = null;
                    }
                }
                // 已配对就把当前消息交给房间处理
                if (room != null) {
                    line = room.play(player, line);
                    // 清除房间记录，再处理房间交回的消息
                    synchronized (this) {
                        session.room = null;
                    }
                    continue;
                }
                // 玩家离开大厅时结束当前线程
                if (leaving) {
                    return;
                }
                // 收到 JOIN 时检查玩家名和排队状态
                if (!queued && "JOIN".equals(type) && name != null && !name.isBlank()) {
                    player.name = name;
                    // 先回复 WAITING，发送失败就退出
                    if (!player.send(JsonUtil.object("type", "WAITING", "message", "已加入匹配队列，等待对手..."))) {
                        return;
                    }
                    // 回复成功后再尝试匹配对手
                    join(session);
                }
                // 等待玩家发来下一条消息
                line = player.readLine();
            }
        } catch (IOException ignored) {
            // 连接初始化或关闭失败时结束处理
        } finally {
            // 线程退出前从集合中移除连接
            synchronized (this) {
                sockets.remove(socket);
            }
        }
    }

    /** 先到的玩家等候，第二人加入时配对。 */
    private void join(Session session) {
        BattleRoom room;
        // 锁住大厅，避免多人匹配到同一名玩家
        synchronized (this) {
            // 服务停止后不再安排对局
            if (listener.isClosed()) {
                return;
            }
            // 无人等候时，记下当前玩家
            if (waiting == null) {
                waiting = session;
                return;
            }
            // 分配新房间号，让双方进入同一房间
            room = new BattleRoom(nextRoomId++, waiting.player, session.player);
            waiting.room = room;
            session.room = room;
            waiting = null;
        }
        // 释放大厅锁后再通知双方开局
        room.start();
    }

    /** 停止监听，断开玩家连接并清空排队状态。 */
    @Override
    public synchronized void close() {
        // 关闭监听，让 accept 退出等待
        closeSocket(listener);
        // 逐一关闭集合中的玩家连接
        for (Socket socket : sockets) {
            closeSocket(socket);
        }
        waiting = null;
    }

    /** 忽略单次关闭错误，继续关闭其他连接。 */
    private static void closeSocket(Closeable socket) {
        try {
            socket.close();
        } catch (IOException ignored) {
        }
    }

    /** 会话记录玩家连接和大厅分配的房间。 */
    private static final class Session {
        final PlayerConn player;
        BattleRoom room;

        /** 创建会话时先保存玩家连接。 */
        Session(PlayerConn player) {
            this.player = player;
        }
    }
}
