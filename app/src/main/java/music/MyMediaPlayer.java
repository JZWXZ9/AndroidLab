package music;

import android.content.Context;
import android.media.MediaPlayer;
import android.util.Log;

import edu.hitsz.aircraftwar.android.R;

public class MyMediaPlayer{
    private MediaPlayer player;
    private final Context context;

    private boolean bossFlag = false;
    private boolean enabled = true;

    public MyMediaPlayer(Context context){
        this.context = context.getApplicationContext();
    }

    public void setEnabled(boolean enabled) {
        this.enabled = enabled;
        if (!enabled) {
            pause();
        }
    }

    public void playFromRaw(boolean loop){
        release();
        if (!enabled) {
            return;
        }
        if(!bossFlag){
            player = MediaPlayer.create(context, R.raw.bgm);
        }
        else{
            player = MediaPlayer.create(context, R.raw.bgm_boss);
        }
        if(player == null){
            return;
        }
        player.setLooping(loop);
        player.start();
    }

    public void pause() {
        if (player != null && player.isPlaying()) player.pause();
    }

    public void resume() {
        if (!enabled) {
            return;
        }
        if (player != null) player.start();
    }

    public void stop() {
        if (player != null && player.isPlaying()) {
            player.stop();
            player.release();
            player = null;
        }
    }

    public void release() {
        if (player != null) {
            if (player.isPlaying()) player.stop();
            player.release();
            player = null;
        }
    }

    public void setBossFlag(){
        bossFlag = true;
        playFromRaw(true);
    }

    public void resetBossFlag(){
        bossFlag = false;
        playFromRaw(true);
    }
}
