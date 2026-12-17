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

/** 云排行榜的同步 HTTP 接口，由 RankActivity 在子线程调用。 */
public final class CloudRankClient {
    private static final int HTTP_PORT = 8080;
    private static final String RANKS_URL = "http://" + BattleClient.HOST_PUBLIC + ":" + HTTP_PORT + "/api/ranks";
    private static final int TIMEOUT_MS = 5000;

    /** 按难度查榜，保留服务端的名次和删除时使用的 ID。失败返回 null，空榜返回空列表。 */
    public static List<Record> fetchRanks(String difficulty) {
        try {
            JSONArray ranks = new JSONArray(request("GET", "?difficulty=" + difficulty, null));
            List<Record> records = new ArrayList<>();
            for (int i = 0; i < ranks.length(); i++) {
                JSONObject item = ranks.getJSONObject(i);
                Record record = new Record(item.getString("name"), item.getInt("score"),
                        item.getString("time"), item.getLong("id"));
                record.setRank(item.getInt("rank"));
                records.add(record);
            }
            return records;
        } catch (IOException | JSONException e) {
            return null;
        }
    }

    /** 用 JSONObject 组装本局成绩，返回云端记录 ID，失败返回 -1。 */
    public static long uploadRank(String difficulty, Record record) {
        try {
            JSONObject body = new JSONObject();
            body.put("difficulty", difficulty);
            body.put("name", record.getPlayerName());
            body.put("score", record.getScore());
            body.put("time", record.getRecordTime());
            return new JSONObject(request("POST", "", body)).getLong("id");
        } catch (IOException | JSONException e) {
            return -1;
        }
    }

    /** 按云端 ID 删除，记录不存在（404）或请求失败时返回 false。 */
    public static boolean deleteRank(long id) {
        try {
            return new JSONObject(request("DELETE", "?id=" + id, null)).getInt("code") == 200;
        } catch (IOException | JSONException e) {
            return false;
        }
    }

    /** 用 HttpURLConnection 收发 UTF-8 文本，只有 POST 需要写入 JSON 请求体。 */
    private static String request(String method, String query, JSONObject body) throws IOException {
        HttpURLConnection conn = (HttpURLConnection) new URL(RANKS_URL + query).openConnection();
        try {
            conn.setRequestMethod(method);
            conn.setConnectTimeout(TIMEOUT_MS);
            conn.setReadTimeout(TIMEOUT_MS);
            if (body != null) {
                conn.setDoOutput(true);
                conn.setRequestProperty("Content-Type", "application/json; charset=UTF-8");
                try (OutputStream out = conn.getOutputStream()) {
                    out.write(body.toString().getBytes(StandardCharsets.UTF_8));
                }
            }
            int status = conn.getResponseCode();
            if (status != HttpURLConnection.HTTP_OK) {
                throw new IOException("HTTP " + status);
            }
            try (BufferedReader reader = new BufferedReader(
                    new InputStreamReader(conn.getInputStream(), StandardCharsets.UTF_8))) {
                StringBuilder result = new StringBuilder();
                String line;
                while ((line = reader.readLine()) != null) {
                    result.append(line);
                }
                return result.toString();
            }
        } finally {
            conn.disconnect();
        }
    }
}
