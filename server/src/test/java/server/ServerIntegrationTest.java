package server;

import java.io.BufferedReader;
import java.io.BufferedWriter;
import java.io.IOException;
import java.io.InputStream;
import java.io.InputStreamReader;
import java.io.OutputStreamWriter;
import java.net.HttpURLConnection;
import java.net.InetSocketAddress;
import java.net.Proxy;
import java.net.Socket;
import java.net.SocketTimeoutException;
import java.net.URI;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.List;
import java.util.Map;

import server.battle.BattleServer;
import server.protocol.JsonUtil;
import server.rank.RankHttpServer;
import server.rank.RankRecord;
import server.rank.RankStore;

public final class ServerIntegrationTest {
    private static final String LOCALHOST = "127.0.0.1";
    private static final int TIMEOUT_MS = 5000;
    private static final String RANK_TIME = "2026-12-07 12:00:00";

    public static void main(String[] args) throws IOException {
        Path csv = Files.createTempFile("aircraft-ranks-test-", ".csv");
        try (BattleServer battle = new BattleServer(0);
                RankHttpServer http = new RankHttpServer(0, battle.port(), new RankStore(csv))) {
            battle.start();
            http.start();
            testBattle(battle.port(), 180, 120, "WIN", "LOSE");
            testBattle(battle.port(), 120, 120, "DRAW", "DRAW");
            System.out.println("PASS TCP matchmaking, live scores, deaths, WIN/LOSE/DRAW");
            testDisconnect(battle.port());
            System.out.println("PASS TCP disconnect settlement");
            testRankHttp(http.port(), battle.port(), csv);
            System.out.println("PASS HTTP health, rank ordering, deletion, CSV persistence");
        } finally {
            Files.deleteIfExists(csv);
        }
        System.out.println("ALL SERVER INTEGRATION TESTS PASSED!");
    }

    private static void testBattle(int port, int aFinal, int bFinal, String aResult, String bResult)
            throws IOException {
        try (Client a = new Client(port); Client b = new Client(port)) {
            match(a, b);
            a.send("{\"type\":\"SCORE\",\"score\":80}");
            expect(80, JsonUtil.integer(b.receive("OPPONENT_SCORE"), "score"), "initial score from A");

            b.send("{\"type\":\"DEAD\",\"score\":" + bFinal + "}");
            expect(bFinal, JsonUtil.integer(a.receive("OPPONENT_DEAD"), "score"), "final score from B");
            a.expectQuiet();

            // A can still score after B dies, and B still receives updates.
            a.send("{\"type\":\"SCORE\",\"score\":100}");
            expect(100, JsonUtil.integer(b.receive("OPPONENT_SCORE"), "score"), "score after first death");
            a.send("{\"type\":\"DEAD\",\"score\":" + aFinal + "}");
            expect(aFinal, JsonUtil.integer(b.receive("OPPONENT_DEAD"), "score"), "final score from A");
            expectGameOver(a, aFinal, bFinal, aResult, "BOTH_DEAD");
            expectGameOver(b, bFinal, aFinal, bResult, "BOTH_DEAD");
        }
    }

    private static void testDisconnect(int port) throws IOException {
        try (Client a = new Client(port); Client b = new Client(port)) {
            match(a, b);
            a.send("{\"type\":\"SCORE\",\"score\":30}");
            expect(30, JsonUtil.integer(b.receive("OPPONENT_SCORE"), "score"), "remaining player's score");
            b.send("{\"type\":\"SCORE\",\"score\":90}");
            expect(90, JsonUtil.integer(a.receive("OPPONENT_SCORE"), "score"), "leaving player's score");
            b.close();
            expectGameOver(a, 30, 90, "WIN", "OPPONENT_DISCONNECTED");
        }
    }

    private static void match(Client a, Client b) throws IOException {
        a.send("{\"type\":\"JOIN\",\"name\":\"飞行员 A\"}");
        a.receive("WAITING");
        b.send("{\"type\":\"JOIN\",\"name\":\"Pilot B\"}");
        b.receive("WAITING");
        Map<String, Object> aStart = a.receive("START");
        Map<String, Object> bStart = b.receive("START");
        Integer roomId = JsonUtil.integer(aStart, "roomId");
        if (roomId == null || roomId <= 0) {
            throw new AssertionError("Invalid roomId in START: " + aStart);
        }
        expect(roomId, JsonUtil.integer(bStart, "roomId"), "shared room ID");
        expect("飞行员 A", aStart.get("yourName"), "A's name");
        expect("Pilot B", aStart.get("opponentName"), "A's opponent");
        expect("Pilot B", bStart.get("yourName"), "B's name");
        expect("飞行员 A", bStart.get("opponentName"), "B's opponent");
    }

    private static void expectGameOver(Client client, int own, int other, String result, String reason)
            throws IOException {
        Map<String, Object> frame = client.receive("GAME_OVER");
        expect(own, JsonUtil.integer(frame, "yourScore"), "GAME_OVER yourScore");
        expect(other, JsonUtil.integer(frame, "opponentScore"), "GAME_OVER opponentScore");
        expect(result, frame.get("result"), "GAME_OVER result");
        expect(reason, frame.get("reason"), "GAME_OVER reason");
    }

    private static void testRankHttp(int port, int battlePort, Path csv) throws IOException {
        Map<String, Object> health = JsonUtil.parse(request(port, "GET", "/api/health", null));
        expect(200L, health.get("code"), "health code");
        expect("ok", health.get("status"), "health status");
        expect((long) battlePort, health.get("socketPort"), "health TCP port");
        expect((long) port, health.get("httpPort"), "health HTTP port");

        RankRecord low = postRank(port, "EASY", "低分,\"A\"", 20);
        RankRecord high = postRank(port, "EASY", "最高分", 200);
        RankRecord middle = postRank(port, "EASY", "中间分", 70);
        RankRecord hard = postRank(port, "HARD", "其他难度", 300);
        String easy = "/api/ranks?difficulty=EASY";
        expect("[" + rankJson(high, 1) + "," + rankJson(middle, 2) + "," + rankJson(low, 3) + "]",
                request(port, "GET", easy, null), "EASY ranks before deletion");
        Map<String, Object> deleted = JsonUtil.parse(request(port, "DELETE", "/api/ranks?id=" + high.id(), null));
        expect(200L, deleted.get("code"), "delete code");
        expect("deleted", deleted.get("message"), "delete message");
        expect("[" + rankJson(middle, 1) + "," + rankJson(low, 2) + "]",
                request(port, "GET", easy, null), "EASY ranks after deletion");
        expect(List.of(hard, middle, low), new RankStore(csv).list(null, Integer.MAX_VALUE),
                "ranks reloaded from CSV");
    }

    private static RankRecord postRank(int port, String difficulty, String name, int score) throws IOException {
        String body = JsonUtil.object("difficulty", difficulty, "name", name, "score", score, "time", RANK_TIME);
        Map<String, Object> response = JsonUtil.parse(request(port, "POST", "/api/ranks", body));
        expect(200L, response.get("code"), "rank creation code");
        expect("ok", response.get("message"), "rank creation message");
        if (!(response.get("id") instanceof Long id) || id <= 0) {
            throw new AssertionError("Invalid rank ID: " + response);
        }
        return new RankRecord(id, difficulty, name, score, RANK_TIME);
    }

    private static String rankJson(RankRecord record, int rank) {
        return JsonUtil.object("id", record.id(), "rank", rank, "difficulty", record.difficulty(),
                "name", record.name(), "score", record.score(), "time", record.time());
    }

    private static String request(int port, String method, String path, String body) throws IOException {
        HttpURLConnection connection = (HttpURLConnection) URI.create("http://" + LOCALHOST + ":" + port + path)
                .toURL().openConnection(Proxy.NO_PROXY);
        try {
            connection.setRequestMethod(method);
            connection.setConnectTimeout(TIMEOUT_MS);
            connection.setReadTimeout(TIMEOUT_MS);
            if (body != null) {
                connection.setDoOutput(true);
                connection.setRequestProperty("Content-Type", "application/json; charset=UTF-8");
                try (var output = connection.getOutputStream()) {
                    output.write(body.getBytes(StandardCharsets.UTF_8));
                }
            }
            expect(200, connection.getResponseCode(), method + " " + path + " HTTP status");
            try (InputStream input = connection.getInputStream()) {
                return new String(input.readAllBytes(), StandardCharsets.UTF_8);
            }
        } finally {
            connection.disconnect();
        }
    }

    private static void expect(Object expected, Object actual, String context) {
        if (!expected.equals(actual)) {
            throw new AssertionError(context + ": expected " + expected + ", got " + actual);
        }
    }

    private static final class Client implements AutoCloseable {
        private final Socket socket = new Socket();
        private final BufferedReader input;
        private final BufferedWriter output;

        Client(int port) throws IOException {
            try {
                socket.connect(new InetSocketAddress(LOCALHOST, port), TIMEOUT_MS);
                socket.setSoTimeout(TIMEOUT_MS);
                input = new BufferedReader(new InputStreamReader(socket.getInputStream(), StandardCharsets.UTF_8));
                output = new BufferedWriter(new OutputStreamWriter(socket.getOutputStream(), StandardCharsets.UTF_8));
            } catch (IOException e) {
                try (socket) {
                    throw e;
                }
            }
        }

        void send(String json) throws IOException {
            output.write(json);
            output.write('\n');
            output.flush();
        }

        Map<String, Object> receive(String expectedType) throws IOException {
            String line;
            try {
                line = input.readLine();
            } catch (SocketTimeoutException e) {
                throw new AssertionError("Timed out waiting for " + expectedType, e);
            }
            if (line == null) {
                throw new AssertionError("Socket closed while waiting for " + expectedType);
            }
            Map<String, Object> frame = JsonUtil.parse(line);
            expect(expectedType, frame.get("type"), "frame type in " + line);
            return frame;
        }

        void expectQuiet() throws IOException {
            socket.setSoTimeout(200);
            try {
                throw new AssertionError("Unexpected frame or EOF before A died: " + input.readLine());
            } catch (SocketTimeoutException expected) {
                // The game remains active while A is alive.
            } finally {
                socket.setSoTimeout(TIMEOUT_MS);
            }
        }

        @Override
        public void close() throws IOException {
            socket.close();
        }
    }
}
