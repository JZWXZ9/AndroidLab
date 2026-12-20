package server.battle;

import java.util.Map;

import server.protocol.JsonUtil;

/** 房间负责开局、转发分数和判定胜负。 */
final class BattleRoom {
    private final int id;
    private final Player first;
    private final Player second;
    // 用两个标记避免重复开局和结算
    private boolean started;
    private boolean finished;

    /** 保存房间号，为双方分别建立对局记录。 */
    BattleRoom(int id, PlayerConn first, PlayerConn second) {
        this.id = id;
        this.first = new Player(first);
        this.second = new Player(second);
    }

    /** 加锁开局，先发完通知再处理对局消息。 */
    synchronized void start() {
        // 已经开局就不再重复发送通知
        if (started) {
            return;
        }
        started = true;
        // 分别给两名玩家发送 START 消息
        boolean firstOnline = sendStart(first, second);
        boolean secondOnline = sendStart(second, first);
        // 开局通知发送失败时按掉线处理
        if (!firstOnline) {
            disconnect(first, second);
        } else if (!secondOnline) {
            disconnect(second, first);
        }
    }

    /** 逐行处理一名玩家发来的对局消息。 */
    String play(PlayerConn connection, String line) {
        // 处理消息前先确保对局已开始
        start();
        // 根据连接区分当前玩家和对手
        Player player = connection == first.connection ? first : second;
        Player opponent = player == first ? second : first;
        while (true) {
            
            // 房间停止处理时，把当前行交还大厅
            if (!handle(player, opponent, line)) {
                return line;
            }
            // 等待新消息时不占用房间锁
            line = connection.readLine();
        }
    }

    /** synchronized 让房间逐条处理双方消息。 */
    private synchronized boolean handle(Player player, Player opponent, String line) {
        // 本局已结算就停止处理后续消息
        if (finished) {
            return false;
        }
        // 连接断开或读取失败时按掉线结算
        if (line == null) {
            disconnect(player, opponent);
            return false;
        }
        // 解析消息，格式错误就跳过这一条
        Map<String, Object> frame;
        try {
            frame = JsonUtil.parse(line);
        } catch (IllegalArgumentException e) {
            return true;
        }
        // 玩家主动退出也按掉线处理
        String type = JsonUtil.string(frame, "type");
        if ("QUIT".equals(type)) {
            disconnect(player, opponent);
            return false;
        }
        // 玩家已阵亡或分数无效时忽略本次上报
        Integer score = JsonUtil.integer(frame, "score");
        if (player.dead || score == null) {
            return true;
        }
        // 收到 SCORE 后更新分数并转发给对手
        if ("SCORE".equals(type)) {
            player.score = score;
            // 转发失败时判定对手掉线
            if (!opponent.connection.send(JsonUtil.object("type", "OPPONENT_SCORE", "score", score))) {
                disconnect(opponent, player);
            }
        } else if ("DEAD".equals(type)) {
            // 标记玩家已阵亡，记下最终分数
            player.score = score;
            player.dead = true;
            // 把阵亡消息和最终分数发给对手
            boolean delivered = opponent.connection.send(JsonUtil.object("type", "OPPONENT_DEAD", "score", score));
            // 双方都阵亡后，分别发送结算结果
            if (opponent.dead) {
                finished = true;
                sendGameOver(player, opponent, result(player, opponent), "BOTH_DEAD");
                sendGameOver(opponent, player, result(opponent, player), "BOTH_DEAD");
            } else if (!delivered) {
                // 对手尚未阵亡但通知失败，按掉线结算
                disconnect(opponent, player);
            }
        }
        return true;
    }

    /** 向玩家发送房间号和双方的名字。 */
    private boolean sendStart(Player player, Player opponent) {
        return player.connection.send(JsonUtil.object("type", "START", "roomId", id,
                "yourName", player.connection.name, "opponentName", opponent.connection.name));
    }

    /** 关闭掉线玩家的连接，直接判对手获胜。 */
    private void disconnect(Player player, Player opponent) {
        finished = true;
        player.connection.close();
        sendGameOver(opponent, player, "WIN", "OPPONENT_DISCONNECTED");
    }

    /** 同分判平局，否则分高的一方获胜。 */
    private static String result(Player player, Player opponent) {
        if (player.score == opponent.score) {
            return "DRAW";
        }
        return player.score > opponent.score ? "WIN" : "LOSE";
    }

    /** 向玩家发送双方分数、胜负结果和结算原因。 */
    private static void sendGameOver(Player player, Player opponent, String result, String reason) {
        player.connection.send(JsonUtil.object("type", "GAME_OVER", "yourScore", player.score,
                "opponentScore", opponent.score, "result", result, "reason", reason));
    }

    /** 保存一名玩家本局的分数和阵亡状态。 */
    private static final class Player {
        final PlayerConn connection;
        int score;
        boolean dead;

        /** 把玩家的连接保存在本局记录中。 */
        Player(PlayerConn connection) {
            this.connection = connection;
        }
    }
}
