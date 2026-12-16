package dev.local.hongguotv;

import android.app.Activity;
import android.os.Bundle;
import android.view.KeyEvent;
import android.view.View;
import android.view.WindowManager;
import android.widget.Toast;

public class PlayerActivity extends Activity {
    private PlaybackScreen playback;

    @Override public void onCreate(Bundle saved){
        super.onCreate(saved);
        getWindow().addFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON);
        getWindow().getDecorView().setSystemUiVisibility(5894|View.SYSTEM_UI_FLAG_LAYOUT_STABLE);
        playback=new PlaybackScreen(this,null,null);
        try {
            playback.restoreEpisode(getIntent(),saved);
        }catch(org.json.JSONException error){
            Toast.makeText(this,"剧集数据无效",Toast.LENGTH_LONG).show();
            finish();
            return;
        }
        setContentView(playback.buildView());
        playback.focusPicture();
    }
    @Override protected void onStart(){super.onStart();if(!isFinishing())playback.start();}
    @Override protected void onStop(){playback.stop();super.onStop();}
    @Override public boolean dispatchKeyEvent(KeyEvent event){
        return playback!=null&&playback.handleKey(event)||super.dispatchKeyEvent(event);
    }
    @Override public void onBackPressed(){if(!playback.dismissPanel())finish();}
    @Override protected void onSaveInstanceState(Bundle out){playback.saveState(out);super.onSaveInstanceState(out);}
    @Override protected void onDestroy(){playback.close();super.onDestroy();}
}
