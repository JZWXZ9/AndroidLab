package music;

import android.content.Context;
import android.media.MediaPlayer;
import android.util.Log;

public class MyMediaPlayer{
    private MediaPlayer player;
    private final Context context;

    public MyMediaPlayer(Context context){
        this.context = context.getApplicationContext();
    }

    public void playFromRaw(int resId, boolean loop){
        release();
        player = MediaPlayer.create(context, resId);
        if(player == null){
            Log.e("Music", "create failed, resId=" + resId);
            return;
        }
        player.setLooping(loop);
        player.start();
    }

    public void pause() {
        if (player != null && player.isPlaying()) player.pause();
    }

    public void resume() {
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
}
