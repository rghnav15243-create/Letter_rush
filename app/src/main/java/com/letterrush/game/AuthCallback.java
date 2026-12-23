package com.letterrush.game;

import android.app.Activity;
import android.content.Intent;
import android.os.Bundle;

/** Receives letterrush://auth-callback from the browser after Google sign-in and hands it to the open game. */
public class AuthCallback extends Activity {
  @Override protected void onCreate(Bundle b) {
    super.onCreate(b);
    Intent fwd = new Intent(this, MainActivity.class);
    fwd.setData(getIntent() == null ? null : getIntent().getData());
    fwd.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK | Intent.FLAG_ACTIVITY_CLEAR_TOP | Intent.FLAG_ACTIVITY_SINGLE_TOP);
    startActivity(fwd);
    finish();
  }
}
