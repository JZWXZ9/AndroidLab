package main;

import android.app.Activity;
import android.content.Intent;
import android.os.Bundle;
import android.view.View;
import android.widget.Button;

import edu.hitsz.aircraftwar.android.R;

/**
 * 难度选择主菜单页面（对应 Lab 3 实验内容 1、2：页面布局 + 点击监听 + Intent 页面跳转）。
 * 采用课件 2.1.2 的“Activity 实现 View.OnClickListener”方式统一响应 4 个难度按钮，
 * 通过显式 Intent 将选择的难度传递给 GameActivity 启动对应游戏场景。
 */
public class MainActivity extends Activity implements View.OnClickListener {

    // Intent 传参用的键名常量，MainActivity 写入、GameActivity 读取，防止拼写不一致
    public static final String EXTRA_DIFFICULTY = "difficulty";

    /**
     * Activity 创建时由系统调用：加载主菜单 XML 布局，并给 4 个难度按钮注册点击监听。
     */
    @Override
    protected void onCreate(Bundle savedInstanceState) {
        super.onCreate(savedInstanceState);
        // setContentView() 把 res/layout/activity_main.xml 渲染为当前屏幕界面
        setContentView(R.layout.activity_main);

        // findViewById() 按 XML 中声明的 android:id 找到对应按钮控件
        Button btnPeaceful = findViewById(R.id.btn_peaceful);
        Button btnEasy = findViewById(R.id.btn_easy);
        Button btnNormal = findViewById(R.id.btn_normal);
        Button btnHard = findViewById(R.id.btn_hard);
        Button btnRank = findViewById(R.id.btn_rank);

        // 注册点击监听器（由当前 Activity 的 onClick 方法统一分发）
        btnPeaceful.setOnClickListener(this);
        btnEasy.setOnClickListener(this);
        btnNormal.setOnClickListener(this);
        btnHard.setOnClickListener(this);
        btnRank.setOnClickListener(this);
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

        // 显式 Intent：指明目标页面 GameActivity，并用 putExtra() 传递难度参数
        Intent intent = new Intent(this, GameActivity.class);
        intent.putExtra(EXTRA_DIFFICULTY, difficulty);
        startActivity(intent);
    }
}
