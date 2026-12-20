package server.rank;

/** record 封装一条成绩，自动生成取值方法。 */
public record RankRecord(long id, String difficulty, String name, int score, String time) {}
