# Lab 5 服务端代码阅读导读（AircraftWarServer）

> **用途**：帮你快速掌握整个独立 Java 服务端的结构与逻辑，方便源码审批与实验五验收答辩。  
> **工程特点**：纯 JDK 17（零第三方依赖），共 **8 个源码文件**，精简解耦后逻辑清晰、零循环依赖。

---

## 一、推荐阅读入口（先看两份自然语言逻辑拆解）

- **联机对战模块（TCP 8888）详细白话逻辑**：[docs/battle_logic.md](docs/battle_logic.md)
- **云排行榜模块（HTTP 8080 + CSV）详细白话逻辑**：[docs/record_logic.md](docs/record_logic.md)
- **客户端联调协议契约**：[PROTOCOL.md](PROTOCOL.md)
- **实验报告与公网部署验收记录**：[LAB5_SERVER_REPORT.md](LAB5_SERVER_REPORT.md)

---

## 二、全局文件地图与单向依赖

```mermaid
flowchart TD
    Main["ServerMain.java (33行)<br/>统一入口：8888 + 8080 + data/ranks.csv"]
    Main --> BS["BattleServer.java (159行)<br/>大厅前台：监听连接 + 候场配对"]
    Main --> HS["RankHttpServer.java (153行)<br/>HTTP 窗口：/api/health 与 /api/ranks"]
    BS --> BR["BattleRoom.java (131行)<br/>包间裁判：开局 + 实时得分 + 阵亡/断线结算"]
    BS --> PC["PlayerConn.java (47行)<br/>对讲机：Socket 按行读写封装"]
    BR --> PC
    HS --> RS["RankStore.java (128行)<br/>账本管理员：内存排序 + CSV 持久化"]
    RS --> RR["RankRecord.java (4行)<br/>成绩卡片：5 个原始字段"]
    BS -.-> JU["JsonUtil.java (147行)<br/>轻量 JSON 解析/拼装工具"]
    BR -.-> JU
    HS -.-> JU
```

| 顺序 | 模块 | 文件 | 行数 | 一句话看懂它是干什么的 |
| :---: | :--- | :--- | :---: | :--- |
| 1 | 入口 | [ServerMain.java](src/main/java/server/ServerMain.java) | 33 | 固定端口 `8888` / `8080` 与 CSV 路径，拉起两个服务并注册关闭钩子 |
| 2 | Battle | [PlayerConn.java](src/main/java/server/battle/PlayerConn.java) | 47 | 封装单条 `Socket` 的 UTF-8 按行读/写与关闭，零业务逻辑 |
| 3 | Battle | [BattleServer.java](src/main/java/server/battle/BattleServer.java) | 159 | TCP 8888 联机大厅：接收连接、等待 `JOIN`、单候场位两两配对进房 |
| 4 | Battle | [BattleRoom.java](src/main/java/server/battle/BattleRoom.java) | 131 | 双人包间：发 `START`、转 `SCORE`/`DEAD`、阵亡冻分、双方阵亡或掉线判胜负 |
| 5 | Rank | [RankRecord.java](src/main/java/server/rank/RankRecord.java) | 4 | Java `record` 纯数据类，保存 `id / difficulty / name / score / time` |
| 6 | Rank | [RankStore.java](src/main/java/server/rank/RankStore.java) | 128 | 读写 `data/ranks.csv`（支持引号/逗号转义）、按分数降序与 ID 升序查榜 |
| 7 | Rank | [RankHttpServer.java](src/main/java/server/rank/RankHttpServer.java) | 153 | JDK 内置 `HttpServer` 处理 `GET / POST / DELETE / OPTIONS` 并回 JSON |
| 8 | 工具 | [JsonUtil.java](src/main/java/server/protocol/JsonUtil.java) | 147 | 零依赖 JSON 工具：当作黑盒调用 `parse / string / integer / object` 即可 |

---

## 三、验收答辩高频提问速查（5 题）

1. **为什么双人对战用 TCP Socket，云排行榜用 HTTP？**  
   双人对战需要服务端在对方得分或阵亡瞬间**主动推送**给对手，必须用全双工 TCP 长连接（Socket）；云排行榜属于非实时“一问一答”，用 HTTP 更简单、易调试（`curl` / 浏览器直接测）。
2. **TCP 是字节流，怎么解决粘包/拆包问题？**  
   按课件约定采用「一行一帧 JSON」：发送端每条 JSON 末尾写 `\n` 并立即 flush，接收端用 `BufferedReader.readLine()` 按行切分。
3. **Battle 模块怎么做到低耦合和线程安全？**  
   严格单向依赖 `BattleServer → BattleRoom → PlayerConn`，零循环依赖；`BattleServer` 的锁只管大厅候场位和分房，`BattleRoom` 的锁只管单个房间内部的分数与结算，锁不嵌套、不同房间互不阻塞。
4. **为什么 `RankRecord` 里不存名次 `rank`？**  
   增删记录会导致名次整体变化，因此只持久化原始 5 个字段，查榜排序后再动态生成 `1, 2, 3...` 的连续名次返回。
5. **部署到阿里云后，关闭 SSH 终端服务会不会停？**  
   不会。已注册为 Linux `systemd` 常驻服务（`/etc/systemd/system/aircraft-server.service`），支持开机自启和异常自动拉起，可用 `systemctl status aircraft-server` 和 `journalctl -u aircraft-server -f` 查看状态与日志。
