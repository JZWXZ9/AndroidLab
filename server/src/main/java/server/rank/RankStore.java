package server.rank;

import java.io.BufferedReader;
import java.io.BufferedWriter;
import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;

/** 用 CSV 保存成绩，读写时加锁防止冲突。 */
public final class RankStore {
    // 表头列出每条成绩的五个字段
    private static final String HEADER = "id,difficulty,name,score,time";
    // 按分数从高到低排序，同分时编号小的在前
    private static final Comparator<RankRecord> RANK_ORDER = Comparator.comparingInt(RankRecord::score)
            .reversed().thenComparingLong(RankRecord::id);

    private final Path file;
    // 用列表保存成绩，空榜从 1 开始编号
    private final List<RankRecord> records = new ArrayList<>();
    private long nextId = 1;

    /** 启动时把已有的成绩读入内存。 */
    public RankStore(Path file) throws IOException {
        // 转成绝对路径，文件不存在就保留空榜
        this.file = file.toAbsolutePath().normalize();
        if (Files.notExists(this.file)) {
            return;
        }
        // 用缓冲流按行读取，读完自动关闭文件
        try (BufferedReader reader = Files.newBufferedReader(this.file, StandardCharsets.UTF_8)) {
            String line = reader.readLine(); // 跳过表头
            // 文件为空时直接结束加载
            if (line == null) {
                return;
            }
            // 逐行读取成绩，跳过空白行
            while ((line = reader.readLine()) != null) {
                if (line.isBlank()) {
                    continue;
                }
                // 拆分各列，只处理正好有五列的记录
                List<String> row = parseCsvLine(line);
                if (row.size() != 5) {
                    continue;
                }
                // 把编号和分数转成数字，存入成绩列表
                long id = Long.parseLong(row.get(0));
                int score = Integer.parseInt(row.get(3));
                records.add(new RankRecord(id, row.get(1), row.get(2), score, row.get(4)));
                // 让下一个编号大于已读到的最大编号
                nextId = Math.max(nextId, id + 1);
            }
        }
    }

    /** 加锁新增成绩，保存后返回记录编号。 */
    public synchronized long add(String difficulty, String name, int score, String time) throws IOException {
        // 分配自增编号，把新成绩加入列表
        long id = nextId++;
        records.add(new RankRecord(id, difficulty, name, score, time));
        // 把更新后的排行榜写回文件
        save();
        return id;
    }

    /** 按编号删除成绩，返回是否删除成功。 */
    public synchronized boolean delete(long id) throws IOException {
        // 从列表中移除编号匹配的记录
        boolean removed = records.removeIf(record -> record.id() == id);
        // 只有成功删除记录才重写文件
        if (removed) {
            save();
        }
        return removed;
    }

    /** 按难度查榜，未指定难度时查全部。 */
    public synchronized List<RankRecord> list(String difficulty, int limit) {
        // 用 Stream 筛选排序，最多取 limit 条
        return records.stream()
                .filter(record -> difficulty == null || difficulty.equals(record.difficulty()))
                .sorted(RANK_ORDER)
                .limit(limit)
                .toList();
    }

    /** 用内存里的全部成绩覆盖写入 CSV 文件。 */
    private void save() throws IOException {
        // 保存前先创建缺少的父目录
        if (file.getParent() != null) {
            Files.createDirectories(file.getParent());
        }
        // newBufferedWriter 创建缓冲写入流
        try (BufferedWriter writer = Files.newBufferedWriter(file, StandardCharsets.UTF_8)) {
            // 先写表头，再换到下一行
            writer.write(HEADER);
            writer.newLine();
            // 按表头顺序把每条成绩写成一行
            for (RankRecord r : records) {
                writer.write(r.id() + "," + csvField(r.difficulty()) + "," + csvField(r.name())
                        + "," + r.score() + "," + csvField(r.time()));
                writer.newLine();
            }
        }
    }

    /** 含逗号或双引号的字段用双引号包起来。 */
    private static String csvField(String value) {
        if (value.contains(",") || value.contains("\"")) {
            // 字段内部的双引号要连续写两次
            return "\"" + value.replace("\"", "\"\"") + "\"";
        }
        return value;
    }

    /** 把一行 CSV 拆成多个字段。 */
    private static List<String> parseCsvLine(String line) {
        // 暂存当前字段，记录是否在引号内
        List<String> fields = new ArrayList<>();
        StringBuilder current = new StringBuilder();
        boolean inQuotes = false;
        // 逐个读取字符，区分引号内外的逗号
        for (int i = 0; i < line.length(); i++) {
            char ch = line.charAt(i);
            if (inQuotes) {
                // 引号内保留逗号，并识别转义的双引号
                if (ch == '"' && i + 1 < line.length() && line.charAt(i + 1) == '"') {
                    current.append('"'); // 两个连续双引号还原为一个
                    i++;
                } else if (ch == '"') {
                    inQuotes = false;
                } else {
                    current.append(ch);
                }
            } else if (ch == '"') {
                // 从这里开始，逗号也算字段内容
                inQuotes = true;
            } else if (ch == ',') {
                // 引号外遇到逗号，保存当前字段再清空缓冲区
                fields.add(current.toString());
                current.setLength(0);
            } else {
                current.append(ch);
            }
        }
        // 到达行尾时补上最后一个字段
        fields.add(current.toString());
        return fields;
    }
}
