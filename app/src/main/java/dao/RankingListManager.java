package dao;

import android.content.ContentValues;
import android.content.Context;
import android.database.Cursor;
import android.database.sqlite.SQLiteDatabase;

import java.util.ArrayList;
import java.util.Collections;
import java.util.List;

public class RankingListManager implements RecordDao{
    private RankingListHelper helper;
    private SQLiteDatabase db;

    private String difficulty;

    public RankingListManager(Context context, String difficulty){
        this.helper = new RankingListHelper(context);
        this.db = helper.getWritableDatabase();
        this.difficulty = difficulty;

    }


    @Override
    public List<Record> getAllRecords() {
        List<Record> rankingList = new ArrayList<>();
        Cursor c = db.query(
                this.difficulty,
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
                long id = c.getLong(c.getColumnIndexOrThrow("_id"));
                Record newRecord = new Record(name,score,time,id);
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
        long rowId = db.insert(this.difficulty, null, cv);
    }

    @Override
    public void deleteRecord(long id) {
        db.delete(this.difficulty, "_id = ?", new String[]{String.valueOf(id)});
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
