package dao;

import java.time.LocalDateTime;
import java.time.format.DateTimeFormatter;

/**
 * 排行榜单条游戏记录实体类（复用原桌面版 Record.java）。
 * 实现 Comparable<Record> 按得分降序排序，并预留 id 字段方便队友后续做任务 4（SQLite）时直接复用。
 */
public class Record implements Comparable<Record> {

    private static final DateTimeFormatter TIME_FORMATTER =
            DateTimeFormatter.ofPattern("yyyy-MM-dd HH:mm:ss");

    private long id = -1;       // 预留数据库主键（文件存储版不使用，保持 -1）
    private int rank;           // 名次（从 1 开始）
    private String playerName;  // 玩家名
    private int score;          // 得分
    private String recordTime;  // 记录时间

    /**
     * 新增一条游戏记录时使用，自动填充当前系统时间。
     */
    public Record(String playerName, int score) {
        this.playerName = playerName;
        this.score = score;
        this.recordTime = LocalDateTime.now().format(TIME_FORMATTER);
        this.rank = 0;
    }

    /**
     * 从文件读取历史记录时使用。
     */
    public Record(String playerName, int score, String recordTime) {
        this.playerName = playerName;
        this.score = score;
        this.recordTime = recordTime;
        this.rank = 0;
    }

    public Record(String playerName, int score, String recordTime, long id) {
        this.playerName = playerName;
        this.score = score;
        this.recordTime = recordTime;
        this.rank = 0;
        this.id = id;
    }

    public long getId() {
        return id;
    }

    public void setId(long id) {
        this.id = id;
    }

    public int getRank() {
        return rank;
    }

    public void setRank(int rank) {
        this.rank = rank;
    }

    public String getPlayerName() {
        return playerName;
    }

    public void setPlayerName(String playerName) {
        this.playerName = playerName;
    }

    public int getScore() {
        return score;
    }

    public void setScore(int score) {
        this.score = score;
    }

    public String getRecordTime() {
        return recordTime;
    }

    public void setRecordTime(String recordTime) {
        this.recordTime = recordTime;
    }

    /**
     * 按得分从高到低排序：分数高的排在前面。
     */
    @Override
    public int compareTo(Record other) {
        return Integer.compare(other.score, this.score);
    }

    @Override
    public String toString() {
        return String.format("%-4d %-12s %-8d %s", rank, playerName, score, recordTime);
    }
}
