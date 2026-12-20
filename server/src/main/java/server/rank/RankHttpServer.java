package server.rank;

import com.sun.net.httpserver.HttpExchange;
import com.sun.net.httpserver.HttpServer;
import java.io.IOException;
import java.net.InetSocketAddress;
import java.net.URLDecoder;
import java.nio.charset.StandardCharsets;
import java.time.LocalDateTime;
import java.time.format.DateTimeFormatter;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.StringJoiner;

import server.protocol.JsonUtil;

/** 用 JDK 的 HttpServer 提供排名接口。 */
public final class RankHttpServer implements AutoCloseable {
    // 为服务端生成的时间指定格式
    private static final DateTimeFormatter TIME_FORMAT = DateTimeFormatter.ofPattern("yyyy-MM-dd HH:mm:ss");

    private final HttpServer server;
    private final RankStore store;
    private final int socketPort;

    /** 创建 HTTP 服务，设置统一的请求入口。 */
    public RankHttpServer(int port, int socketPort, RankStore store) throws IOException {
        // 保存成绩库和对战服务的端口
        this.store = store;
        this.socketPort = socketPort;
        // 把 HTTP 服务绑定到指定端口
        this.server = HttpServer.create(new InetSocketAddress(port), 0);
        // 所有路径的请求都交给 handle 处理
        this.server.createContext("/", this::handle);
        // 传入 null 使用默认的执行器
        this.server.setExecutor(null);
    }

    /** 启动 HTTP 服务，开始接收请求。 */
    public void start() {
        server.start();
    }

    /** 返回 HTTP 服务实际监听的端口。 */
    public int port() {
        return server.getAddress().getPort();
    }

    /** HttpExchange 封装一次请求和响应。 */
    private void handle(HttpExchange exchange) throws IOException {
        // 处理完请求后自动关闭输入流和输出流
        try (exchange) {
            // 读取请求方法和路径，确定调用哪个接口
            String method = exchange.getRequestMethod();
            String path = exchange.getRequestURI().getPath();
            try {
                // 响应浏览器发来的跨域预检请求
                if ("OPTIONS".equals(method)) {
                    sendMessage(exchange, 200, "ok");
                } else if ("/api/health".equals(path) && "GET".equals(method)) {
                    // 健康检查返回运行状态和两个服务的端口
                    sendJson(exchange, 200, JsonUtil.object(
                            "code", 200, "status", "ok", "socketPort", socketPort, "httpPort", port()));
                } else if ("/api/ranks".equals(path)) {
                    // 按请求方法查询、新增或删除成绩
                    switch (method) {
                        case "GET" -> handleList(exchange);
                        case "POST" -> handleAdd(exchange);
                        case "DELETE" -> handleDelete(exchange);
                        // 不支持的请求方法返回 405
                        default -> sendMessage(exchange, 405, "请求方法不受支持");
                    }
                } else {
                    // 找不到对应的接口就返回 404
                    sendMessage(exchange, 404, "接口不存在");
                }
            } catch (IllegalArgumentException e) {
                // 请求参数或格式有误时返回 400
                sendMessage(exchange, 400, e.getMessage());
            } catch (IOException e) {
                // 记录读写错误并返回 500
                System.err.println("排行榜请求处理失败：" + e.getMessage());
                sendMessage(exchange, 500, "服务端读写失败");
            }
        }
    }

    /** 处理 GET 请求，按排序结果生成名次。 */
    private void handleList(HttpExchange exchange) throws IOException {
        // 读取难度参数，查询对应的成绩列表
        Map<String, String> query = parseQuery(exchange);
        List<RankRecord> records = store.list(query.get("difficulty"), Integer.MAX_VALUE);
        // 用 StringJoiner 拼接 JSON 数组
        StringJoiner json = new StringJoiner(",", "[", "]");
        // 名次从 1 开始，删除记录后查榜会重新排名
        int rank = 1;
        for (RankRecord r : records) {
            json.add(JsonUtil.object("id", r.id(), "rank", rank++, "difficulty", r.difficulty(),
                    "name", r.name(), "score", r.score(), "time", r.time()));
        }
        sendJson(exchange, 200, json.toString());
    }

    /** 处理 POST 请求，保存玩家上传的成绩。 */
    private void handleAdd(HttpExchange exchange) throws IOException {
        // 按 UTF-8 读取请求正文并解析 JSON
        String body = new String(exchange.getRequestBody().readAllBytes(), StandardCharsets.UTF_8);
        Map<String, Object> fields = JsonUtil.parse(body);
        // 取出玩家提交的名字和分数
        String name = JsonUtil.string(fields, "name");
        Integer score = JsonUtil.integer(fields, "score");
        // 难度默认选简单模式，时间默认用当前时间
        String difficulty = fields.containsKey("difficulty") ? JsonUtil.string(fields, "difficulty") : "EASY";
        String time = fields.containsKey("time") ? JsonUtil.string(fields, "time")
                : LocalDateTime.now().format(TIME_FORMAT);

        // 名字为空白或字段无效时拒绝提交
        if (name == null || name.isBlank() || score == null || difficulty == null || time == null) {
            sendMessage(exchange, 400, "缺少必要字段或格式错误");
            return;
        }
        // 保存成绩，把新分配的编号返回给客户端
        long id = store.add(difficulty, name, score, time);
        sendJson(exchange, 200, JsonUtil.object("code", 200, "message", "ok", "id", id));
    }

    /** 处理 DELETE 请求，按编号删除成绩。 */
    private void handleDelete(HttpExchange exchange) throws IOException {
        // 从查询参数中取出编号，缺失时返回 400
        String rawId = parseQuery(exchange).get("id");
        if (rawId == null) {
            sendMessage(exchange, 400, "缺少 id 参数");
            return;
        }
        // 把编号转为长整数，再按编号删除
        long id = Long.parseLong(rawId);
        if (store.delete(id)) {
            sendMessage(exchange, 200, "deleted");
        } else {
            // 没有对应记录时返回 404
            sendMessage(exchange, 404, "记录不存在");
        }
    }

    /** 把网址中的查询参数解析成键值对。 */
    private static Map<String, String> parseQuery(HttpExchange exchange) {
        Map<String, String> params = new HashMap<>();
        // 取出问号后面未经解码的查询字符串
        String query = exchange.getRequestURI().getRawQuery();
        if (query != null && !query.isEmpty()) {
            // 按 & 拆分参数，再按首个等号分开键和值
            for (String pair : query.split("&")) {
                String[] kv = pair.split("=", 2);
                // 用 URLDecoder 还原参数名和参数值
                String key = URLDecoder.decode(kv[0], StandardCharsets.UTF_8);
                String value = kv.length == 2 ? URLDecoder.decode(kv[1], StandardCharsets.UTF_8) : "";
                params.put(key, value);
            }
        }
        return params;
    }

    /** 把状态码和提示信息封装成 JSON 返回。 */
    private static void sendMessage(HttpExchange exchange, int status, String message) throws IOException {
        sendJson(exchange, status, JsonUtil.object("code", status, "message", message));
    }

    /** 设置响应头并把 JSON 写回客户端。 */
    private static void sendJson(HttpExchange exchange, int status, String body) throws IOException {
        // 声明响应内容是 UTF-8 编码的 JSON
        exchange.getResponseHeaders().set("Content-Type", "application/json; charset=UTF-8");
        // 允许跨域访问，列出可用的方法和请求头
        exchange.getResponseHeaders().set("Access-Control-Allow-Origin", "*");
        exchange.getResponseHeaders().set("Access-Control-Allow-Methods", "GET, POST, DELETE, OPTIONS");
        exchange.getResponseHeaders().set("Access-Control-Allow-Headers", "Content-Type");
        // 先发送状态码和正文长度，再写入正文
        byte[] bytes = body.getBytes(StandardCharsets.UTF_8);
        exchange.sendResponseHeaders(status, bytes.length);
        exchange.getResponseBody().write(bytes);
    }

    /** 立即停止 HTTP 服务并释放端口。 */
    @Override
    public void close() {
        server.stop(0);
    }
}
