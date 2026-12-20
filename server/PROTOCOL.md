# Aircraft War Android 联调协议

| 环境 | TCP 对战地址 | HTTP 排行榜 Base URL |
| --- | --- | --- |
| 服务端电脑自测 | `127.0.0.1:8888` | `http://127.0.0.1:8080` |
| Android Studio 模拟器连接宿主机 | `10.0.2.2:8888` | `http://10.0.2.2:8080` |
| 阿里云公网 | `120.24.49.132:8888` | `http://120.24.49.132:8080` |

Android 在 `AndroidManifest.xml` 的 `<manifest>` 下声明 `<uses-permission android:name="android.permission.INTERNET" />`。排行榜使用明文 HTTP。面向 Android 9（API 28）及以上的应用可在联调构建的 `<application>` 上设 `android:usesCleartextTraffic="true"`。若已配置 Network Security Config，在对应配置中允许联调地址的明文流量。把网络读写放在后台线程或协程上。

## TCP 对战 · 8888

长连接使用 UTF-8，一行一个 JSON 对象。每帧末尾写入 LF（`\n`）并立即 flush，接收端按行拆帧。分数为 32 位有符号整数，报文类型区分大小写。示例中 A 的名称为 `Pilot A`，B 的名称为 `Pilot B`。

### 加入和匹配

每个客户端建立连接后发送 `JOIN`，`name` 为非空白字符串。

```json
{"type":"JOIN","name":"Pilot A"}
```

入队后各自先收到 `WAITING`，配对成功后各自收到 `START`。双方的 `roomId` 相同，名字字段始终以接收方为视角。下面依次是 A 收到的两帧。

```json
{"type":"WAITING","message":"已加入匹配队列，等待对手..."}
{"type":"START","roomId":1,"yourName":"Pilot A","opponentName":"Pilot B"}
```

### 实时分数和阵亡

A 上报当前总分时，服务端将分数转发给 B。依次为 A 发出的 `SCORE` 和 B 收到的 `OPPONENT_SCORE`。

```json
{"type":"SCORE","score":80}
{"type":"OPPONENT_SCORE","score":80}
```

B 阵亡时发送携带最终总分的 `DEAD`，A 收到 `OPPONENT_DEAD`。B 的分数此时冻结，A 可继续上报分数。

```json
{"type":"DEAD","score":120}
{"type":"OPPONENT_DEAD","score":120}
```

A 随后也发送 `DEAD`，B 先收到 A 的 `OPPONENT_DEAD`，服务端随即向双方各发一帧 `GAME_OVER`。正常结算的 `reason` 为 `BOTH_DEAD`，高分方为 `WIN`，低分方为 `LOSE`。下面前两帧分别是 A 和 B 的结算示例，第三帧是同分时双方各自收到的结算示例。

```json
{"type":"GAME_OVER","yourScore":180,"opponentScore":120,"result":"WIN","reason":"BOTH_DEAD"}
{"type":"GAME_OVER","yourScore":120,"opponentScore":180,"result":"LOSE","reason":"BOTH_DEAD"}
{"type":"GAME_OVER","yourScore":120,"opponentScore":120,"result":"DRAW","reason":"BOTH_DEAD"}
```

### 退出和掉线

客户端可发送 `QUIT`。服务端随后关闭该连接。主动关闭 Socket 也会触发同样的离场处理。

```json
{"type":"QUIT"}
```

对局中离场时，留在房间的一方收到 `GAME_OVER`，`reason` 为 `OPPONENT_DISCONNECTED`，且直接判为 `WIN`。分数取双方最后一次有效上报的总分，未上报的一方记为 0。匹配队列中的玩家退出时只会离队。

```json
{"type":"GAME_OVER","yourScore":30,"opponentScore":90,"result":"WIN","reason":"OPPONENT_DISCONNECTED"}
```

对局结算释放房间，连接仍在线的玩家可再次发送 `JOIN`。排队或对局中重复发送 `JOIN`、未入房时发送 `SCORE` / `DEAD`、非法帧及未知类型均会被忽略。对战结算与排行榜独立，需要上榜时由客户端调用 HTTP 接口。

## HTTP 云排行榜 · 8080

请求和响应的 JSON 使用 UTF-8。POST 设置 `Content-Type: application/json; charset=UTF-8`。请求 JSON 对象的字段值使用字符串或整数。

### 检查健康状态

`GET /api/health` 无请求体。HTTP 200 返回实际监听的两个端口。

```json
{"code":200,"status":"ok","socketPort":8888,"httpPort":8080}
```

### 写入成绩

`POST /api/ranks` 的请求体示例如下。必填的 `name` 为非空白字符串，`score` 为 32 位有符号整数。省略 `difficulty` 时默认为 `EASY`，省略 `time` 时使用服务端本地时间，格式为 `yyyy-MM-dd HH:mm:ss`。显式填写这两个字段时，值须为非空白字符串。队友之间应统一难度值的大小写。

```json
{"name":"Pilot A","score":180,"difficulty":"EASY","time":"2026-12-07 12:00:00"}
```

HTTP 200 返回服务端分配的整数 `id`，删除时使用这个值。

```json
{"code":200,"message":"ok","id":1}
```

### 查询成绩

`GET /api/ranks?difficulty=EASY&limit=10` 无请求体。省略 `difficulty` 时查询全部难度，传入时精确匹配并区分大小写。省略 `limit` 时返回所有匹配项，传入时须为非负 32 位整数。分数降序，同分按 `id` 升序，`rank` 在本次结果中从 1 连续编号。

HTTP 200 的响应体直接是数组，结果为空时返回 `[]`。

```json
[
  {"id":1,"rank":1,"difficulty":"EASY","name":"Pilot A","score":180,"time":"2026-12-07 12:00:00"},
  {"id":2,"rank":2,"difficulty":"EASY","name":"Pilot B","score":120,"time":"2026-12-07 12:01:00"}
]
```

### 删除成绩

`DELETE /api/ranks?id=1` 无请求体，`id` 传入已有记录的整数 ID。HTTP 200 响应如下。

```json
{"code":200,"message":"deleted"}
```

### 预检和失败响应

`OPTIONS /api/health` 和 `OPTIONS /api/ranks` 均无请求体，返回 HTTP 200 和 `{"code":200,"message":"ok"}`。服务端附带允许跨域访问的 CORS 响应头。

| 请求或触发条件 | HTTP 状态 | JSON 响应示例 |
| --- | --- | --- |
| POST 请求体 JSON 格式错误 | 400 | `{"code":400,"message":"JSON 格式错误"}` |
| POST 请求体 `{}` | 400 | `{"code":400,"message":"name、difficulty 和 time 须为非空字符串，score 须为 32 位整数"}` |
| `GET /api/ranks?limit=-1` | 400 | `{"code":400,"message":"limit 须为非负整数"}` |
| `DELETE /api/ranks?id=abc` | 400 | `{"code":400,"message":"id 须为整数"}` |
| 删除不存在的 ID | 404 | `{"code":404,"message":"记录不存在"}` |
| `GET /api/unknown` | 404 | `{"code":404,"message":"接口不存在"}` |
| `PUT /api/ranks` | 405 | `{"code":405,"message":"请求方法不受支持"}` |
| 排行榜请求读写失败 | 500 | `{"code":500,"message":"排行榜请求读写失败"}` |

405 响应携带 `Allow` 头。对 `HEAD` 请求，响应只有状态和头部。

## 本机自测

用独立的 CSV 启动服务，避免联调数据写入默认排行榜。

```powershell
java -jar .\dist\aircraft-server.jar --data-file .\data\ranks-smoke.csv
```

另开 PowerShell 执行下列命令。先写低分，再写高分，查询应按分数降序返回。脚本从 POST 响应取出高分记录的 ID 再删除。

```powershell
$base = 'http://127.0.0.1:8080'
curl.exe -fsS "$base/api/health"
'{"name":"Pilot B","score":120,"difficulty":"EASY"}' |
    curl.exe -fsS -H 'Content-Type: application/json' --data-binary '@-' "$base/api/ranks"
$high = '{"name":"Pilot A","score":180,"difficulty":"EASY"}' |
    curl.exe -fsS -H 'Content-Type: application/json' --data-binary '@-' "$base/api/ranks" |
    ConvertFrom-Json
curl.exe -fsS "$base/api/ranks?difficulty=EASY"
curl.exe -fsS -X DELETE "$base/api/ranks?id=$($high.id)"
curl.exe -fsS "$base/api/ranks?difficulty=EASY"
```

TCP 手测时用两个客户端连接本机 8888，各发一帧 `JOIN` 并等待 `START`。依次发送分数、让 B 阵亡、再让 A 阵亡，检查上述两端报文。也可直接编译并运行纯 JDK 集成测试。测试会启动自己的临时端口和 CSV，因此可独立运行。

```powershell
$testClasses = Join-Path ([IO.Path]::GetTempPath()) ("aircraft-test-" + [guid]::NewGuid())
javac -encoding UTF-8 -cp .\dist\aircraft-server.jar -d $testClasses .\src\test\java\server\ServerIntegrationTest.java
java -cp "$testClasses;.\dist\aircraft-server.jar" server.ServerIntegrationTest
```
