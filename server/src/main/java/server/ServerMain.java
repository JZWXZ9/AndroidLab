package server;

import java.io.IOException;
import java.nio.file.Path;

import server.battle.BattleServer;
import server.rank.RankHttpServer;
import server.rank.RankStore;

/** 服务端入口，统一管理对战和排行榜服务。 */
public final class ServerMain {
    // 指定两个监听端口和成绩文件路径
    private static final int SOCKET_PORT = 8888;
    private static final int HTTP_PORT = 8080;
    private static final Path DATA_FILE = Path.of("data/ranks.csv");

    /** 启动 TCP 对战和 HTTP 排行榜服务。 */
    public static void main(String[] args) throws IOException {
        // 从 CSV 文件加载已有的成绩
        RankStore store = new RankStore(DATA_FILE);
        // 创建对战服务，把实际端口传给排行榜服务
        BattleServer battle = new BattleServer(SOCKET_PORT);
        RankHttpServer http = new RankHttpServer(HTTP_PORT, battle.port(), store);

        // ShutdownHook 在程序退出时关闭服务
        Runtime.getRuntime().addShutdownHook(new Thread(() -> {
            System.out.println("正在关闭服务……");
            // 先断开对战连接，再停止排行榜服务
            battle.close();
            http.close();
            System.out.println("服务已关闭");
        }, "server-shutdown"));

        // 启动对战监听和排行榜接口
        battle.start();
        http.start();
        // 打印监听端口和成绩文件的绝对路径
        System.out.printf("TCP 对战监听端口 %d，HTTP 排行榜监听端口 %d%n", battle.port(), http.port());
        System.out.printf("服务已启动，排行榜文件 %s%n", DATA_FILE.toAbsolutePath().normalize());
    }
}
