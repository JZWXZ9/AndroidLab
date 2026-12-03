package music;

import android.content.Context;
import android.media.AudioAttributes;
import android.media.SoundPool;

import java.util.HashMap;
import java.util.Map;

public class MySoundPool {
    private SoundPool pool;
    private final Map<Integer, Integer> soundIds = new HashMap<>();

    public MySoundPool(){
        AudioAttributes attrs = new AudioAttributes.Builder()
                .setUsage(AudioAttributes.USAGE_GAME)
                .setContentType(AudioAttributes.CONTENT_TYPE_SONIFICATION)
                .build();

        pool = new SoundPool.Builder()
                .setMaxStreams(8)
                .setAudioAttributes(attrs)
                .build();
    }

    public void load(Context context, int... resIds){
        for(int resId : resIds){
            int soundId = pool.load(context,resId,1);
            soundIds.put(resId,soundId);
        }
    }

    public void play(int resId, float volume){
        Integer soundId = soundIds.get(resId);
        if(soundId == null){
            return;
        }
        pool.play(soundId,volume,volume,1,0,1.0f);
    }

    public void release() {
        if (pool != null) {
            pool.release();
            pool = null;
        }
    }
}
