package dao;

import android.content.ContentValues;
import android.content.Context;
import android.database.sqlite.SQLiteDatabase;

import java.util.Collections;
import java.util.List;

public class RankingListManager implements RecordDao{
    RankingListHelper helper;
    SQLiteDatabase db;

    RankingListManager(Context context){
        RankingListHelper helper = new RankingListHelper(context);
        SQLiteDatabase db = helper.getWritableDatabase();
    }


    @Override
    public List<Record> getAllRecords() {


        return Collections.emptyList();
    }

    @Override
    public List<Record> findByPlayerName(String playerName) {
        return Collections.emptyList();
    }

    @Override
    public void addRecord(Record record) {
        ContentValues cv = new ContentValues();
        cv.put("name",  record.getPlayerName());
        cv.put("score", record.getScore());
        cv.put("time",  System.currentTimeMillis());
        long rowId = db.insert("score", null, cv);
    }

    @Override
    public void deleteRecord(int index) {
        db.delete("score", "_id = ?", new String[]{String.valueOf(index)});
    }

    @Override
    public List<Record> getLeaderboard(int limit) {
        return Collections.emptyList();
    }

    @Override
    public void close() {
        RecordDao.super.close();
        db.close();
    }
}
