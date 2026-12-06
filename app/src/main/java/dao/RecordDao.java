package dao;

import java.util.List;

/**
 * 排行榜数据访问接口（复用原桌面版 RecordDao.java，面向接口编程）。
 * 当前任务 1、2 使用文件存储实现 FileRecordDaoImpl；
 * 队友做任务 3（删除）、任务 4（SQLite）时只需继续实现本接口即可无缝替换。
 */
public interface RecordDao {

    /** 获取当前难度的全部记录（已按分数降序排好名次）。 */
    List<Record> getAllRecords();

    /** 按玩家名查找记录。 */
    List<Record> findByPlayerName(String playerName);

    /** 添加一条游戏记录并持久化。 */
    void addRecord(Record record);

    /** 按下标删除记录（预留给任务 3 / 4 使用）。 */
    void deleteRecord(int index);

    /** 获取前 limit 条高分记录。 */
    List<Record> getLeaderboard(int limit);

    /** 释放底层资源（预留给任务 4 SQLite 关闭数据库连接，文件版默认空实现）。 */
    default void close() {
    }
}
