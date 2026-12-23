package com.letterrush.game;

import android.app.Activity;
import android.content.Context;
import android.content.Intent;
import android.content.SharedPreferences;
import android.content.pm.ActivityInfo;
import android.content.pm.PackageManager;
import android.net.Uri;
import android.os.Build;
import android.os.Bundle;
import android.view.WindowManager;
import android.webkit.JavascriptInterface;
import android.webkit.RenderProcessGoneDetail;
import android.webkit.WebResourceRequest;
import android.webkit.WebResourceResponse;
import android.webkit.WebSettings;
import android.webkit.WebView;
import android.webkit.WebViewClient;
import android.widget.FrameLayout;
import android.widget.Toast;
import java.io.ByteArrayInputStream;
import java.util.HashMap;
import java.util.Map;
import org.json.JSONObject;

/**
 * The game runs in a WebView that shows only the pages packed inside the app. Nothing else can load here: other
 * addresses open in the browser, plain http is off, and code is updated only through Google Play.
 */
public class MainActivity extends Activity {
  static final String HOST = "appassets.androidplatform.net", BASE = "https://" + HOST + "/";
  WebView web;
  Billing billing;
  FrameLayout root;
  volatile String pendingAuth = "";
  long lastBack = 0;

  @Override protected void onCreate(Bundle b) {
    super.onCreate(b);
    getWindow().addFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON);
    setRequestedOrientation(ActivityInfo.SCREEN_ORIENTATION_PORTRAIT);
    root = new FrameLayout(this);
    root.setBackgroundColor(0xff1d1b4b);
    root.setOnApplyWindowInsetsListener((v, in) -> {
      v.setPadding(in.getSystemWindowInsetLeft(), in.getSystemWindowInsetTop(), in.getSystemWindowInsetRight(), in.getSystemWindowInsetBottom());
      return in;
    });
    setContentView(root);
    billing = new Billing(this);
    openWeb();
    web.loadUrl(BASE + (takeCallback(getIntent()) ? "game.html?auth=1#match" : "launcher.html"));
    StreakAlarm.schedule(this);
  }

  void openWeb() {
    web = new WebView(this);
    WebSettings s = web.getSettings();
    s.setJavaScriptEnabled(true);
    s.setDomStorageEnabled(true);
    s.setMediaPlaybackRequiresUserGesture(false);
    s.setAllowFileAccess(false);
    s.setAllowContentAccess(false);
    s.setGeolocationEnabled(false);
    s.setMixedContentMode(WebSettings.MIXED_CONTENT_NEVER_ALLOW);
    web.setWebViewClient(new Pages());
    web.addJavascriptInterface(new Bridge(), "Android");
    root.removeAllViews();
    root.addView(web, new FrameLayout.LayoutParams(-1, -1));
  }

  class Pages extends WebViewClient {
    @Override public WebResourceResponse shouldInterceptRequest(WebView v, WebResourceRequest r) {
      Uri u = r.getUrl();
      if (!HOST.equals(u.getHost())) return null;
      String name = u.getPath() == null ? "" : u.getPath().substring(1);
      try {
        if (name.matches("[a-z_]+\\.(html|js|json)")) {
          String type = name.endsWith(".html") ? "text/html" : name.endsWith(".js") ? "text/javascript" : "application/json";
          Map<String, String> h = new HashMap<>();
          h.put("X-Content-Type-Options", "nosniff");
          return new WebResourceResponse(type, "utf-8", 200, "OK", h, getAssets().open(name));
        }
      } catch (Exception e) { /* not in the app: 404 below */ }
      return new WebResourceResponse("text/plain", "utf-8", 404, "Not Found", new HashMap<>(), new ByteArrayInputStream(new byte[0]));
    }
    @Override public boolean shouldOverrideUrlLoading(WebView v, WebResourceRequest r) {
      if (HOST.equals(r.getUrl().getHost()) && "https".equals(r.getUrl().getScheme())) return false;
      openOutside(r.getUrl().toString());
      return true;
    }
    @Override public boolean onRenderProcessGone(WebView v, RenderProcessGoneDetail d) {
      root.removeAllViews(); v.destroy(); openWeb(); web.loadUrl(BASE + "launcher.html");
      return true;
    }
  }

  void openOutside(String url) {
    if (url == null || !url.startsWith("https://")) return;
    runOnUiThread(() -> { try { startActivity(new Intent(Intent.ACTION_VIEW, Uri.parse(url))); } catch (Exception e) { /* no browser */ } });
  }

  /** Sends one message to the page: window.lrBill({...}). JSON is quoted by JSONObject, so it cannot break out of the call. */
  void tell(JSONObject m) {
    String js = m.toString().replace("\u2028", "\\u2028").replace("\u2029", "\\u2029");
    runOnUiThread(() -> { if (web != null) web.evaluateJavascript("window.lrBill&&lrBill(" + js + ")", null); });
  }

  /** Google sign-in returns here as letterrush://auth-callback?code=... (the code is useless without the secret kept in the page). */
  boolean takeCallback(Intent i) {
    Uri u = i == null ? null : i.getData();
    if (u == null || !"letterrush".equals(u.getScheme()) || !"auth-callback".equals(u.getHost())) return false;
    pendingAuth = u.toString();
    return true;
  }

  @Override protected void onNewIntent(Intent i) {
    super.onNewIntent(i);
    setIntent(i);
    if (takeCallback(i) && web != null) web.loadUrl(BASE + "game.html?auth=1#match");
  }
  @Override protected void onResume() { super.onResume(); if (web != null) web.onResume(); }
  @Override protected void onPause() { if (web != null) web.onPause(); super.onPause(); }
  @Override protected void onDestroy() { billing.close(); if (web != null) { root.removeAllViews(); web.destroy(); web = null; } super.onDestroy(); }

  /* Back button / back gesture: the page steps back; only on the main menu does a second back within 2 seconds close the app. */
  @SuppressWarnings("deprecation")
  @Override public void onBackPressed() {
    web.evaluateJavascript("(window.lrBackGo?window.lrBackGo():(window.lrBack?window.lrBack():'exit'))", r -> {
      if (r != null && r.contains("ok")) return;
      String cur = web.getUrl();
      if (cur != null && cur.contains("game.html")) { web.loadUrl(BASE + "launcher.html"); return; }
      long now = System.currentTimeMillis();
      if (now - lastBack < 2000) finish();
      else { lastBack = now; Toast.makeText(this, "Press back again to exit", Toast.LENGTH_SHORT).show(); }
    });
  }

  SharedPreferences prefs() { return getSharedPreferences("lr", MODE_PRIVATE); }

  class Bridge {
    @JavascriptInterface public void ready() { }
    @JavascriptInterface public String takeAuth() { String s = pendingAuth; pendingAuth = ""; return s; }
    @JavascriptInterface public void openUrl(String url) { openOutside(url); }
    @JavascriptInterface public void setStreak(int n, String day, String lang) { prefs().edit().putInt("streak", n).putString("streakDay", day).putString("lang", lang).apply(); }
    @JavascriptInterface public void askNotify() {
      if (Build.VERSION.SDK_INT < 33 || prefs().getBoolean("asked", false)) return;
      prefs().edit().putBoolean("asked", true).apply();
      runOnUiThread(() -> { if (checkSelfPermission("android.permission.POST_NOTIFICATIONS") != PackageManager.PERMISSION_GRANTED) requestPermissions(new String[]{"android.permission.POST_NOTIFICATIONS"}, 5); });
    }
    @SuppressWarnings("deprecation")
    @JavascriptInterface public void vibrate(String pattern) {
      try {
        String[] p = String.valueOf(pattern).split(",");
        if (p.length == 0 || p.length > 20) return;
        long[] pat = new long[p.length + 1];
        for (int i = 0; i < p.length; i++) pat[i + 1] = Math.max(0, Math.min(1000, Long.parseLong(p[i].trim())));
        android.os.Vibrator v = (android.os.Vibrator) getSystemService(Context.VIBRATOR_SERVICE);
        if (v == null || !v.hasVibrator()) return;
        v.vibrate(pat, -1, new android.media.AudioAttributes.Builder().setUsage(android.media.AudioAttributes.USAGE_GAME)
          .setContentType(android.media.AudioAttributes.CONTENT_TYPE_SONIFICATION).build());
      } catch (Exception e) { /* a bad pattern is ignored */ }
    }
    // coins: the page only asks; what was paid for is decided by the server, which checks with Google
    @JavascriptInterface public void loadProducts() { billing.loadProducts(); }
    @JavascriptInterface public boolean buy(String product, String user) { return billing.buy(product, user); }
    @JavascriptInterface public void restorePurchases() { billing.restore(); }
    @JavascriptInterface public void finishPurchase(String token) { billing.finish(token); }
  }
}
