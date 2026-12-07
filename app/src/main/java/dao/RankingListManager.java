package dao;

import android.content.ContentValues;
import android.content.Context;
import android.database.Cursor;
import android.database.sqlite.SQLiteDatabase;

import java.util.ArrayList;
import java.util.Collections;
import java.util.List;

public class RankingListManager implements RecordDao{
    RankingListHelper helper;
    SQLiteDatabase db;

    RankingListManager(Context context){
        helper = new RankingListHelper(context);
        db = helper.getWritableDatabase();
    }


    @Override
    public List<Record> getAllRecords() {
        List<Record> rankingList = new ArrayList<>();
        Cursor c = db.query(
                "rank",
                null,
                null,
                null,
                null,
                null,
                "score DESC");

        try{
            while(c.moveToNext()){
                String name = c.getString(c.getColumnIndexOrThrow("name"));
                int score = c.getInt(c.getColumnIndexOrThrow("score"));
                String time = c.getString(c.getColumnIndexOrThrow("time"));
                Record newRecord = new Record(name,score,time);
                rankingList.add(newRecord);
            }
        }finally {
            c.close();
        }
        return rankingList;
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
        cv.put("time",  record.getRecordTime());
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
