# 实验五（Lab 5）服务端设计与实现报告

> **项目名称**：飞机大战（Aircraft War）Android 联机服务端  
> **负责模块**：独立 Java 服务端（双人联机对战 TCP Socket + 云排行榜 HTTP + 阿里云公网部署）  
> **服务端工程路径**：`D:\G\java_coding\AircraftWarServer`  
> **客户端联调协议**：详见同目录 [PROTOCOL.md](PROTOCOL.md)

---

## 一、实验目标与分工

对照实验五课件要求，本组采用 **C/S 架构 + 前后端并行分工**：
- **服务端（本人负责）**：独立纯 JDK Java 项目，统一承载两项必做网络功能：
  1. **双人联机对战（TCP Socket，端口 `8888`）**：支持双人匹配开局、实时得分转发、双方阵亡或掉线时的胜负裁决；
  2. **云排行榜（HTTP REST API，端口 `8080`）**：支持成绩上传（`POST`）、按难度降序查榜（`GET`）、按 ID 删除（`DELETE`）、健康探活（`GET /api/health`）以及 CSV 文件持久化落盘。
- **客户端（队友负责）**：按照 [PROTOCOL.md](PROTOCOL.md) 接入 TCP Socket 联机对战页面和 HTTP 云排行榜请求。

---

## 二、技术选型与总体架构

| 功能模块 | 选型技术 | 选型理由（对照课件第 7 页） |
| :--- | :--- | :--- |
| **双人联机对战** | `java.net.ServerSocket` + `Socket`（TCP 长连接） | 需要服务端主动向对手实时推送得分与阵亡事件，TCP 全双工长连接延迟低、零依赖；采用「一行一帧 UTF-8 JSON（`println` + `readLine`）」解决 TCP 字节流粘包/拆包问题。 |
| **云排行榜** | JDK 内置 `com.sun.net.httpserver.HttpServer` | 上传和查榜属于非实时「请求—响应」场景，HTTP 接口可直接用 `curl` / 浏览器独立调试，且 JDK 内置类零外部依赖，打成单 JAR 上云最省事。 |
| **持久化存储** | UTF-8 CSV 文件（`data/ranks.csv`） | 零外部驱动依赖，启动自动加载、增删即时落盘，支持按难度过滤和 `score DESC, id ASC` 排序。 |

```mermaid
flowchart LR
    A["玩家 A 手机<br/>(Android 客户端)"] <-->|"TCP 8888<br/>一行一帧 JSON"| S1["BattleServer<br/>(匹配队列 + BattleRoom)"]
    B["玩家 B 手机<br/>(Android 客户端)"] <-->|"TCP 8888<br/>一行一帧 JSON"| S1
    A -->|"HTTP 8080<br/>POST / GET / DELETE"| S2["RankHttpServer<br/>(JDK HttpServer)"]
    S2 <--> D["RankStore<br/>(data/ranks.csv)"]
```

---

## 三、核心模块与实现说明

服务端共 8 个纯 JDK 源码文件（编译目标 `--release 17`，零第三方依赖）：

1. **统一入口 `server/ServerMain.java`**：
   - 解析启动参数 `--socket-port`（默认 `8888`）、`--http-port`（默认 `8080`）、`--data-file`（默认 `data/ranks.csv`）；
   - 同时拉起 `BattleServer` 与 `RankHttpServer`，注册 `Runtime.getRuntime().addShutdownHook(...)` 在退出时优雅关闭监听端口和客户端连接。
2. **协议工具 `server/protocol/JsonUtil.java`**：
   - 纯 JDK 实现轻量 JSON 对象解析与安全转义序列化，用于收发对战报文和排行榜 JSON。
3. **联机对战模块 `server/battle/`**：
   - **`BattleServer.java`**：`ServerSocket` 循环 `accept()`，每连接交由线程池运行 `ClientHandler`；使用 `synchronized` 串行保护等待队列 `waiting` 和房间状态变更，队列满 2 人即创建 `BattleRoom` 并广播 `START`。
   - **`BattleRoom.java`**：维护两名玩家的姓名、当前分数与阵亡标志；任一方上报 `SCORE` 立刻向另一方转发 `OPPONENT_SCORE`；任一方上报 `DEAD` 转发 `OPPONENT_DEAD` 并冻结其分数；**双方均阵亡**时比较最终分判定 `WIN / LOSE / DRAW` 并广播 `GAME_OVER`（`reason: "BOTH_DEAD"`）；若对战中一方掉线或 `QUIT`，直接判在线方 `WIN`（`reason: "OPPONENT_DISCONNECTED"`）并释放房间。
   - **`ClientHandler.java`**：封装单个 `Socket` 的 UTF-8 `BufferedReader` / `PrintWriter` 读写循环，异常或 EOF 时自动触发 `disconnected()` 清理。
4. **云排行榜模块 `server/rank/`**：
   - **`RankRecord.java` & `RankStore.java`**：线程安全地维护自增 `id`、内存记录与 UTF-8 CSV 文件读写，查询时按分数降序（同分按 `id` 升序）生成连续排名 `rank = 1, 2, ...`。
   - **`RankHttpServer.java`**：注册 `/api/health` 与 `/api/ranks`，支持 `GET / POST / DELETE / OPTIONS`，统一返回 `application/json; charset=UTF-8` 与 CORS 跨域头，并对非法 JSON、非法参数、404/405 返回规范错误码。

---

## 四、本地打包与自动化联调测试结果

使用 Microsoft JDK 21.0.10（`--release 17`）在本机完成独立打包与端到端联调验证：

1. **一键打包可执行 JAR**：
   - 执行 `.\build.ps1` → 成功产出 `dist/aircraft-server.jar`（约 24.5 KB，零外部依赖）。
2. **自动化端到端集成测试（`src/test/java/server/ServerIntegrationTest.java`）**：
   - 覆盖双客户端 TCP 匹配 `WAITING → START`、实时分数转发 `SCORE → OPPONENT_SCORE`、单方阵亡 `OPPONENT_DEAD`、双方阵亡 `WIN/LOSE/DRAW` 结算、对战中强制断线 `OPPONENT_DISCONNECTED` 结算，以及 HTTP 健康检查、`POST /api/ranks`、`GET /api/ranks?difficulty=EASY` 排序、`DELETE /api/ranks?id=...` 和重启重载 CSV 文件持久化。
   - 实测输出：
     ```text
     Built D:\G\java_coding\AircraftWarServer\dist\aircraft-server.jar
     PASS TCP matchmaking, live scores, deaths, WIN/LOSE/DRAW
     PASS TCP disconnect settlement
     PASS HTTP health, rank ordering, deletion, CSV persistence
     ALL SERVER INTEGRATION TESTS PASSED!
     ```

---

## 五、阿里云公网部署与实测验收（`120.24.49.132`）

### 1. 云端运行环境与部署方式
- **服务器**：阿里云 ECS `120.24.49.132`（`iZwz97a2v6z6coiq2hqkmrZ`，Ubuntu 26.04 LTS）
- **运行环境**：已安装 `openjdk-21-jre-headless`（`OpenJDK 21.0.13.1`），安全组入方向已放行 **TCP `8888`** 和 **TCP `8080`**（原个人网站端口未受影响）。
- **部署路径与托管**：
  - 可执行包：`/opt/aircraft-server/aircraft-server.jar`
  - 排行榜持久化文件：`/opt/aircraft-server/data/ranks.csv`
  - `systemd` 常驻服务：`/etc/systemd/system/aircraft-server.service`（已配置 `systemctl enable` 开机自启与 `Restart=on-failure` 异常自动拉起，运行状态 `active`，`LISTEN *:8888` 与 `LISTEN *:8080`）。

### 2. 公网端到端实测结果（本机直连 `120.24.49.132`）
从本机 Windows 跨公网直接向 `120.24.49.132:8080`（HTTP）和 `120.24.49.132:8888`（双客户端 TCP Socket）执行完整端到端烟雾测试，实测返回如下（测试数据已自动清理）：

```text
HTTP /api/health => {"code":200,"status":"ok","socketPort":8888,"httpPort":8080}
HTTP POST /api/ranks => {"code":200,"message":"ok","id":1}
HTTP GET /api/ranks?difficulty=EASY => [{"id":1,"rank":1,"difficulty":"EASY","name":"SmokeTester","score":777,"time":"2026-12-07 17:11:40"}]
HTTP DELETE /api/ranks?id=1 => {"code":200,"message":"deleted"}
TCP START P1 => {"type":"START","roomId":1,"yourName":"CloudA","opponentName":"CloudB"}
TCP START P2 => {"type":"START","roomId":1,"yourName":"CloudB","opponentName":"CloudA"}
TCP SCORE P2 <= {"type":"OPPONENT_SCORE","score":420}
TCP GAME_OVER P1 => {"type":"GAME_OVER","yourScore":550,"opponentScore":300,"result":"WIN","reason":"BOTH_DEAD"}
TCP GAME_OVER P2 => {"type":"GAME_OVER","yourScore":300,"opponentScore":550,"result":"LOSE","reason":"BOTH_DEAD"}
ALL PUBLIC ALIYUN CLOUD TESTS PASSED!
```

### 3. 日常运维与复测命令
```bash
# 阿里云服务器内查看状态、实时日志或重启服务
systemctl status aircraft-server
journalctl -u aircraft-server -f
systemctl restart aircraft-server
```

```powershell
# 本机公网快速探活
curl.exe -fsS http://120.24.49.132:8080/api/health
```
