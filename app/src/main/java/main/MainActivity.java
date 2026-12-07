package main;

import android.app.Activity;
import android.content.Intent;
import android.os.Bundle;
import android.util.Log;
import android.view.View;
import android.widget.Button;
import android.widget.EditText;
import android.widget.ImageButton;
import android.widget.Toast;

import java.io.BufferedReader;
import java.io.BufferedWriter;
import java.io.IOException;
import java.io.InputStreamReader;
import java.io.OutputStreamWriter;
import java.io.PrintWriter;
import java.net.InetSocketAddress;
import java.net.Socket;
import java.net.UnknownHostException;

import edu.hitsz.aircraftwar.android.R;

/**
 * 难度选择主菜单页面（对应 Lab 3 实验内容 1、2、3：页面布局 + 点击监听 + 音乐开关 + Intent 页面跳转）。
 * 采用课件 2.1.2 的“Activity 实现 View.OnClickListener”方式统一响应 4 个难度按钮与排行榜入口，
 * 右上角喇叭按钮控制全局音效开关，并通过显式 Intent 传给 GameActivity。
 */
public class MainActivity extends Activity implements View.OnClickListener {

    // Intent 传参用的键名常量，MainActivity 写入、GameActivity 读取，防止拼写不一致
    public static final String EXTRA_DIFFICULTY = "difficulty";
    public static final String EXTRA_MUSIC = "music_enabled";

    private Socket socket;
    private BufferedReader in;
    private PrintWriter writer;
    private EditText txt;
    private static  final String TAG = "MainActivity";
    private boolean musicEnabled = true;

    private String ipAdress = "8.8.8.8";

    private int port = 8888;

    /**
     * Activity 创建时由系统调用：加载主菜单 XML 布局，并给难度按钮、排行榜按钮和喇叭开关注册监听。
     */
    @Override
    protected void onCreate(Bundle savedInstanceState) {
        super.onCreate(savedInstanceState);
        // setContentView() 把 res/layout/activity_main.xml 渲染为当前屏幕界面
        setContentView(R.layout.activity_main);

        // findViewById() 按 XML 中声明的 android:id 找到对应控件
        Button btnPeaceful = findViewById(R.id.btn_peaceful);
        Button btnEasy = findViewById(R.id.btn_easy);
        Button btnNormal = findViewById(R.id.btn_normal);
        Button btnHard = findViewById(R.id.btn_hard);
        Button btnRank = findViewById(R.id.btn_rank);
        ImageButton btnMusicToggle = findViewById(R.id.btn_music_toggle);

        // 注册点击监听器（由当前 Activity 的 onClick 方法统一分发）
        btnPeaceful.setOnClickListener(this);
        btnEasy.setOnClickListener(this);
        btnNormal.setOnClickListener(this);
        btnHard.setOnClickListener(this);
        btnRank.setOnClickListener(this);

        // 喇叭按钮：点一下切换开启/静音，并切换对应喇叭图标和提示
        updateMusicButton(btnMusicToggle);
        btnMusicToggle.setOnClickListener(v -> {
            musicEnabled = !musicEnabled;
            updateMusicButton(btnMusicToggle);
            Toast.makeText(this, musicEnabled ? "音效已开启" : "音效已静音",
                    Toast.LENGTH_SHORT).show();
        });
    }

    private void updateMusicButton(ImageButton button) {
        button.setImageResource(musicEnabled ? R.drawable.ic_volume_on : R.drawable.ic_volume_off);
        button.setContentDescription(musicEnabled ? "静音" : "开启音效");
    }

    /**
     * View.OnClickListener 回调：根据点击的按钮 ID 跳转游戏页或排行榜页。
     */
    @Override
    public void onClick(View v) {
        int id = v.getId();
        if (id == R.id.btn_rank) {
            Intent rankIntent = new Intent(this, RankActivity.class);
            rankIntent.putExtra(RankActivity.EXTRA_DIFFICULTY, "EASY");
            startActivity(rankIntent);
            return;
        }

        String difficulty;
        if (id == R.id.btn_peaceful) {
            difficulty = "PEACEFUL";
        } else if (id == R.id.btn_normal) {
            difficulty = "NORMAL";
        } else if (id == R.id.btn_hard) {
            difficulty = "HARD";
        } else {
            difficulty = "EASY";
        }

        // 显式 Intent：指明目标页面 GameActivity，并用 putExtra() 传递难度与音量开关参数
        Intent intent = new Intent(this, GameActivity.class);
        intent.putExtra(EXTRA_DIFFICULTY, difficulty);
        intent.putExtra(EXTRA_MUSIC, musicEnabled);
        startActivity(intent);
    }

    protected class NetConn extends Thread{
        @Override
        public void run(){
            try{
                socket = new Socket();
                socket.connect(new InetSocketAddress(ipAdress,port),5000);
                in = new BufferedReader(new InputStreamReader(socket.getInputStream(),"utf-8"));
                writer = new PrintWriter(new BufferedWriter(
                        new OutputStreamWriter(socket.getOutputStream(),"utf-8")),true);
                //接收服务器发送的数据
                String fromserver = null;
                try{
                    while((fromserver = in.readLine())!=null)
                    {
                        String msg = fromserver;
                        runOnUiThread(() -> {txt.setText(msg);});
                    }
                    Log.i(TAG, "检测到服务器关闭连接，客户端开始关闭");
                    // 客户端关闭Socket
                    socket.close();
                    runOnUiThread(() -> { txt.setText("connection closed");});
                }catch (IOException ex){
                    ex.printStackTrace();
                }
            }catch(UnknownHostException ex){
                ex.printStackTrace();
            }catch(IOException ex){
                ex.printStackTrace();
            }
        }
    }
}
