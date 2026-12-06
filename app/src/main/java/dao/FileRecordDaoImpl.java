package dao;

import android.content.Context;

import java.io.BufferedReader;
import java.io.BufferedWriter;
import java.io.File;
import java.io.FileInputStream;
import java.io.FileOutputStream;
import java.io.IOException;
import java.io.InputStreamReader;
import java.io.OutputStreamWriter;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.List;

/**
 * 排行榜 DAO 的 Android 内部文件存储实现（改造自桌面版 RecordDaoImpl）。
 *
 * 与桌面版的核心区别：
 * Android 应用运行在沙箱里，不能写相对路径 "resources/records"，
 * 需要调用 context.getApplicationContext().getFilesDir() 获取系统分配的私有目录
 * （实际路径位于 /data/data/edu.hitsz.aircraftwar.android/files/records/<难度>.csv）。
 */
public class FileRecordDaoImpl implements RecordDao {

    private static final String RECORDS_DIR_NAME = "records";
    private static final String FILE_EXTENSION = ".csv";

    private final File dataDir;
    private final String difficulty;
    private List<Record> records;

    public FileRecordDaoImpl(Context context, String difficulty) {
        // getFilesDir() 返回 Android 应用专属私有文件目录，无需申请存储权限，卸载应用自动清理
        this.dataDir = new File(context.getApplicationContext().getFilesDir(), RECORDS_DIR_NAME);
        this.difficulty = difficulty;
        this.records = new ArrayList<>();
        ensureDataDirExists();
        loadRecordsFromFile();
    }

    private void ensureDataDirExists() {
        if (!dataDir.exists()) {
            dataDir.mkdirs();
        }
    }

    private File getDataFile() {
        return new File(dataDir, difficulty + FILE_EXTENSION);
    }

    /**
     * 从当前难度的 CSV 文件读取历史记录，按分数降序排序并更新名次。
     */
    public void loadRecordsFromFile() {
        File file = getDataFile();
        records = new ArrayList<>();
        if (!file.exists()) {
            return;
        }

        try (BufferedReader reader = new BufferedReader(
                new InputStreamReader(new FileInputStream(file), StandardCharsets.UTF_8))) {
            // 跳过首行表头
            reader.readLine();
            String line;
            while ((line = reader.readLine()) != null) {
                String[] parts = line.split(",");
                if (parts.length == 3) {
                    String playerName = parts[0];
                    int score = Integer.parseInt(parts[1]);
                    String recordTime = parts[2];
                    records.add(new Record(playerName, score, recordTime));
                }
            }
        } catch (IOException | NumberFormatException e) {
            e.printStackTrace();
            records = new ArrayList<>();
        }

        updateRanks();
    }

    /**
     * 把内存中的全部记录写回私有 CSV 文件。
     */
    private void saveRecordsToFile() {
        ensureDataDirExists();
        File file = getDataFile();
        try (BufferedWriter writer = new BufferedWriter(
                new OutputStreamWriter(new FileOutputStream(file), StandardCharsets.UTF_8))) {
            writer.write("playerName,score,recordTime");
            writer.newLine();

            for (Record record : records) {
                // 避免昵称里带逗号导致下次按逗号切分错列
                String safeName = record.getPlayerName().replace(",", " ").replace("\n", "").trim();
                writer.write(safeName + "," + record.getScore() + "," + record.getRecordTime());
                writer.newLine();
            }
        } catch (IOException e) {
            e.printStackTrace();
        }
    }

    /**
     * 按分数降序排序，并依次重算 1, 2, 3... 的名次。
     */
    private void updateRanks() {
        records.sort(null);
        for (int i = 0; i < records.size(); i++) {
            records.get(i).setRank(i + 1);
        }
    }

    @Override
    public List<Record> getAllRecords() {
        return new ArrayList<>(records);
    }

    @Override
    public List<Record> findByPlayerName(String playerName) {
        List<Record> result = new ArrayList<>();
        for (Record record : records) {
            if (record.getPlayerName().equals(playerName)) {
                result.add(record);
            }
        }
        return result;
    }

    @Override
    public void addRecord(Record record) {
        records.add(record);
        updateRanks();
        saveRecordsToFile();
    }

    @Override
    public void deleteRecord(int index) {
        if (index >= 0 && index < records.size()) {
            records.remove(index);
            updateRanks();
            saveRecordsToFile();
        }
    }

    @Override
    public List<Record> getLeaderboard(int limit) {
        int end = Math.min(limit, records.size());
        return new ArrayList<>(records.subList(0, end));
    }
}
