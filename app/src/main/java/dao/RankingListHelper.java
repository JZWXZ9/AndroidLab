package dao;

import android.content.Context;
import android.database.sqlite.SQLiteDatabase;
import android.database.sqlite.SQLiteOpenHelper;

public class RankingListHelper extends SQLiteOpenHelper {

    private static final String DB_NAME = "game.db";
    private static final int DB_VERSION = 1;

    private String difficulty;

    public RankingListHelper(Context context, String difficulty) {
        super(context, DB_NAME, null, DB_VERSION);
        this.difficulty = difficulty;
    }

    // 只在库第一次创建时调用一次
    @Override
    public void onCreate(SQLiteDatabase db) {
        db.execSQL("CREATE TABLE " + this.difficulty + "(" +
                "_id INTEGER PRIMARY KEY AUTOINCREMENT, " +
                "name TEXT NOT NULL, " +
                "score INTEGER NOT NULL, " +
                "time TEXT NOT NULL)");
    }

    // 版本号变大时调用，用来升级表结构
    @Override
    public void onUpgrade(SQLiteDatabase db, int oldV, int newV) {
        // 直接丢弃原有数据
        db.execSQL("DROP TABLE IF EXISTS " + this.difficulty);
        onCreate(db);
    }
}
