package server.battle;

import java.io.BufferedReader;
import java.io.IOException;
import java.io.InputStreamReader;
import java.io.PrintWriter;
import java.net.Socket;
import java.nio.charset.StandardCharsets;

/** 通过一条 TCP 连接收发玩家消息。 */
final class PlayerConn {
    private final Socket socket;
    private final BufferedReader input;
    private final PrintWriter output;
    String name;

    /** 用 Socket 与一名玩家双向通信。 */
    PlayerConn(Socket socket) throws IOException {
        this.socket = socket;
        // BufferedReader 按行读取玩家消息
        input = new BufferedReader(new InputStreamReader(socket.getInputStream(), StandardCharsets.UTF_8));
        // PrintWriter 把文本写回客户端
        output = new PrintWriter(socket.getOutputStream(), false, StandardCharsets.UTF_8);
    }

    /** 读取一行消息，断线或读取失败返回 null。 */
    String readLine() {
        try {
            return input.readLine();
        } catch (IOException e) {
            return null;
        }
    }

    /** 发送一条 JSON 消息，用换行符标记结束。 */
    boolean send(String json) {
        output.write(json);
        output.write('\n');
        // checkError 刷新缓冲区并检查写入错误
        return !output.checkError();
    }

    /** 关闭连接，让阻塞的读写操作退出。 */
    void close() {
        try {
            socket.close();
        } catch (IOException ignored) {
        }
    }
}
