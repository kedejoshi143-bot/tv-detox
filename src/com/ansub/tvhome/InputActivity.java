package com.ansub.tvhome;

import android.app.Activity;
import android.media.AudioManager;
import android.media.tv.TvContract;
import android.media.tv.TvView;
import android.os.Bundle;
import android.view.KeyEvent;
import android.util.Log;
import android.widget.Toast;

// Native passthrough player; no vendor permission or external player required by this code.
public class InputActivity extends Activity {
    private static final String TAG = "DetoxHdmiAudio";
    private TvView tv;
    private AudioManager audio;
    private boolean active;
    private boolean focusRequested;
    private float sessionVolume;

    private final AudioManager.OnAudioFocusChangeListener audioFocus = change -> {
        if (!active) return;
        switch (change) {
            case AudioManager.AUDIOFOCUS_GAIN: sessionVolume = 1f; break;
            case AudioManager.AUDIOFOCUS_LOSS_TRANSIENT_CAN_DUCK: sessionVolume = 0.2f; break;
            case AudioManager.AUDIOFOCUS_LOSS:
            case AudioManager.AUDIOFOCUS_LOSS_TRANSIENT: sessionVolume = 0f; break;
            default: return;
        }
        applySessionVolume();
        Log.i(TAG, "Focus change=" + change);
    };
    private void applySessionVolume() {
        if (tv != null) tv.setStreamVolume(sessionVolume);
    }
    @Override public void onCreate(Bundle state) {
        super.onCreate(state);
        String id = getIntent().getStringExtra("inputId");
        if (id == null || id.isEmpty()) { finish(); return; }
        audio = (AudioManager) getSystemService(AUDIO_SERVICE);
        setVolumeControlStream(AudioManager.STREAM_MUSIC);
        tv = new TvView(this);
        setContentView(tv);
        tv.setFocusable(true);
        tv.requestFocus();
        tv.setCallback(new TvView.TvInputCallback() {
            @Override public void onConnectionFailed(String inputId) {
                Toast.makeText(InputActivity.this, "Input connection failed", Toast.LENGTH_LONG).show();
                finish();
            }
            @Override public void onDisconnected(String inputId) { finish(); }
            @Override public void onVideoAvailable(String inputId) {
                if (active) applySessionVolume();
                Log.i(TAG, "Video available; session volume=" + sessionVolume);
            }
        });
        try { tv.tune(id, TvContract.buildChannelUriForPassthroughInput(id)); }
        catch (RuntimeException e) {
            Toast.makeText(this, "Input unavailable", Toast.LENGTH_LONG).show();
            finish();
        }
    }
    @Override protected void onResume() {
        super.onResume();
        if (tv == null || isFinishing()) return;
        active = true;
        int result = AudioManager.AUDIOFOCUS_REQUEST_FAILED;
        if (audio != null) {
            result = audio.requestAudioFocus(audioFocus, AudioManager.STREAM_MUSIC,
                    AudioManager.AUDIOFOCUS_GAIN);
        }
        focusRequested = result == AudioManager.AUDIOFOCUS_REQUEST_GRANTED;
        sessionVolume = focusRequested ? 1f : 0f;
        applySessionVolume();
        Log.i(TAG, "Focus request result=" + result);
    }
    @Override protected void onPause() {
        active = false;
        sessionVolume = 0f;
        applySessionVolume();
        if (audio != null && focusRequested) audio.abandonAudioFocus(audioFocus);
        focusRequested = false;
        super.onPause();
    }
    @Override public boolean dispatchKeyEvent(KeyEvent event) {
        if (event.getKeyCode() == KeyEvent.KEYCODE_BACK) {
            if (event.getAction() == KeyEvent.ACTION_UP) finish();
            return true;
        }
        return super.dispatchKeyEvent(event);
    }
    @Override protected void onStop() {
        super.onStop();
        if (tv != null) tv.reset();
        finish();
    }
}
