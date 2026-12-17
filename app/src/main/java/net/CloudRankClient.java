package net;

import org.json.JSONArray;
import org.json.JSONException;
import org.json.JSONObject;

import java.io.BufferedReader;
import java.io.IOException;
import java.io.InputStreamReader;
import java.io.OutputStream;
import java.net.HttpURLConnection;
import java.net.URL;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.List;

import dao.Record;

/** 云端榜请求同步执行，页面在子线程调用。 */
public final class CloudRankClient {
    // 用服务器地址和端口拼出云端榜网址
    private static final int HTTP_PORT = 8080;
    private static final String RANKS_URL = "http://" + BattleClient.HOST_PUBLIC + ":" + HTTP_PORT + "/api/ranks";
    private static final int TIMEOUT_MS = 5000;

    /** 按难度查询云端榜，空榜返回空列表。 */
    public static List<Record> fetchRanks(String difficulty) {
        try {
            // 用 JSONArray 解析 GET 返回的数组
            JSONArray ranks = new JSONArray(request("GET", "?difficulty=" + difficulty, null));
            List<Record> records = new ArrayList<>();
            for (int i = 0; i < ranks.length(); i++) {
                // 逐条读取 JSONObject 中的成绩和 ID
                JSONObject item = ranks.getJSONObject(i);
                Record record = new Record(item.getString("name"), item.getInt("score"),
                        item.getString("time"), item.getLong("id"));
                // 保留服务器给出的名次，按原顺序加入列表
                record.setRank(item.getInt("rank"));
                records.add(record);
            }
            return records;
        } catch (IOException | JSONException e) {
            // 请求或解析失败时返回 null，区别于空榜
            return null;
        }
    }

    /** 把本局成绩上传到对应难度的云端榜。 */
    public static long uploadRank(String difficulty, Record record) {
        try {
            // 用 JSONObject 封装难度和本局成绩
            JSONObject body = new JSONObject();
            body.put("difficulty", difficulty);
            body.put("name", record.getPlayerName());
            body.put("score", record.getScore());
            body.put("time", record.getRecordTime());
            // 用 POST 提交成绩，取回服务器分配的 ID
            return new JSONObject(request("POST", "", body)).getLong("id");
        } catch (IOException | JSONException e) {
            // 请求或解析出错时返回 -1
            return -1;
        }
    }

    /** 用 DELETE 按记录 ID 删除云端成绩。 */
    public static boolean deleteRank(long id) {
        try {
            // 响应中的 code 为 200 才算删除成功
            return new JSONObject(request("DELETE", "?id=" + id, null)).getInt("code") == 200;
        } catch (IOException | JSONException e) {
            // 记录不存在或请求失败时返回 false
            return false;
        }
    }

    /** 统一发送 HTTP 请求并返回响应正文。 */
    private static String request(String method, String query, JSONObject body) throws IOException {
        // 用 HttpURLConnection 创建连接
        HttpURLConnection conn = (HttpURLConnection) new URL(RANKS_URL + query).openConnection();
        try {
            // 设置请求方式，连接和读取超时都设为 5 秒
            conn.setRequestMethod(method);
            conn.setConnectTimeout(TIMEOUT_MS);
            conn.setReadTimeout(TIMEOUT_MS);
            // 上传时允许写入数据，指定内容为 JSON
            if (body != null) {
                conn.setDoOutput(true);
                conn.setRequestProperty("Content-Type", "application/json; charset=UTF-8");
                // 通过输出流写入 UTF-8 编码的 JSON
                try (OutputStream out = conn.getOutputStream()) {
                    out.write(body.toString().getBytes(StandardCharsets.UTF_8));
                }
            }
            // HTTP 状态码不是 200 时抛出异常
            int status = conn.getResponseCode();
            if (status != HttpURLConnection.HTTP_OK) {
                throw new IOException("HTTP " + status);
            }
            // 用 BufferedReader 逐行读取响应
            try (BufferedReader reader = new BufferedReader(
                    new InputStreamReader(conn.getInputStream(), StandardCharsets.UTF_8))) {
                // 用 StringBuilder 拼接各行响应内容
                StringBuilder result = new StringBuilder();
                String line;
                while ((line = reader.readLine()) != null) {
                    result.append(line);
                }
                return result.toString();
            }
        } finally {
            // 无论请求是否成功，最后都断开连接
            conn.disconnect();
        }
    }
}
