package com.ansub.tvhome;

import android.app.Activity;
import android.media.tv.TvContract;
import android.media.tv.TvView;
import android.os.Bundle;
import android.view.KeyEvent;
import android.widget.Toast;

// Native passthrough player; no vendor permission or external player required by this code.
public class InputActivity extends Activity {
    private TvView tv;
    @Override public void onCreate(Bundle state) {
        super.onCreate(state);
        String id = getIntent().getStringExtra("inputId");
        if (id == null || id.isEmpty()) { finish(); return; }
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
        });
        try { tv.tune(id, TvContract.buildChannelUriForPassthroughInput(id)); }
        catch (RuntimeException e) {
            Toast.makeText(this, "Input unavailable", Toast.LENGTH_LONG).show();
            finish();
        }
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
