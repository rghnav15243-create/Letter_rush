package com.letterrush.game;

import com.android.billingclient.api.BillingClient;
import com.android.billingclient.api.BillingClient.BillingResponseCode;
import com.android.billingclient.api.BillingClient.ProductType;
import com.android.billingclient.api.BillingClientStateListener;
import com.android.billingclient.api.BillingFlowParams;
import com.android.billingclient.api.BillingResult;
import com.android.billingclient.api.ConsumeParams;
import com.android.billingclient.api.PendingPurchasesParams;
import com.android.billingclient.api.ProductDetails;
import com.android.billingclient.api.Purchase;
import com.android.billingclient.api.QueryProductDetailsParams;
import com.android.billingclient.api.QueryPurchasesParams;
import java.util.ArrayList;
import java.util.Collections;
import java.util.List;
import java.util.Map;
import java.util.concurrent.ConcurrentHashMap;
import org.json.JSONArray;
import org.json.JSONObject;

/** Google Play purchases. Never gives coins itself: it hands the purchase token to the page, which sends it to the server. */
class Billing {
  static final String[] IDS = {"coins_10", "coins_30", "coins_100"};
  final MainActivity act;
  final BillingClient client;
  final Map<String, ProductDetails> products = new ConcurrentHashMap<>();
  final List<Runnable> waiting = new ArrayList<>();
  boolean connecting = false;

  Billing(MainActivity a) {
    act = a;
    client = BillingClient.newBuilder(a.getApplicationContext())
      .setListener((r, list) -> {
        int c = r.getResponseCode();
        if (c == BillingResponseCode.OK && list != null) deliver(list, true);
        else if (c == BillingResponseCode.USER_CANCELED) say("cancel");
        else if (c == BillingResponseCode.ITEM_ALREADY_OWNED) restore();   // paid earlier but not delivered yet
        else say("error");
      })
      .enablePendingPurchases(PendingPurchasesParams.newBuilder().enableOneTimeProducts().build())
      .enableAutoServiceReconnection()
      .build();
  }

  void say(String t) { try { act.tell(new JSONObject().put("t", t)); } catch (Exception e) { /* cannot happen: constant keys */ } }

  synchronized void run(Runnable r) {
    if (client.isReady()) { r.run(); return; }
    waiting.add(r);
    if (connecting) return;
    connecting = true;
    client.startConnection(new BillingClientStateListener() {
      @Override public void onBillingSetupFinished(BillingResult b) {
        List<Runnable> todo;
        synchronized (Billing.this) { connecting = false; todo = new ArrayList<>(waiting); waiting.clear(); }
        if (b.getResponseCode() == BillingResponseCode.OK) for (Runnable x : todo) x.run();
      }
      @Override public void onBillingServiceDisconnected() { synchronized (Billing.this) { connecting = false; } }
    });
  }

  void loadProducts() {
    run(() -> {
      List<QueryProductDetailsParams.Product> l = new ArrayList<>();
      for (String id : IDS) l.add(QueryProductDetailsParams.Product.newBuilder().setProductId(id).setProductType(ProductType.INAPP).build());
      client.queryProductDetailsAsync(QueryProductDetailsParams.newBuilder().setProductList(l).build(), (r, res) -> {
        if (r.getResponseCode() != BillingResponseCode.OK) return;
        try {
          JSONArray a = new JSONArray();
          for (ProductDetails d : res.getProductDetailsList()) {
            ProductDetails.OneTimePurchaseOfferDetails o = d.getOneTimePurchaseOfferDetails();
            if (o == null) continue;
            products.put(d.getProductId(), d);
            a.put(new JSONObject().put("id", d.getProductId()).put("price", o.getFormattedPrice()));
          }
          act.tell(new JSONObject().put("t", "products").put("list", a));
        } catch (Exception e) { say("error"); }
      });
    });
  }

  /** user = the player's account id. Google stores it with the purchase, and the server refuses it for any other account. */
  boolean buy(String product, String user) {
    ProductDetails d = products.get(String.valueOf(product));
    if (d == null || user == null || !user.matches("[0-9a-f-]{36}")) return false;
    act.runOnUiThread(() -> {
      BillingResult r = client.launchBillingFlow(act, BillingFlowParams.newBuilder()
        .setProductDetailsParamsList(Collections.singletonList(BillingFlowParams.ProductDetailsParams.newBuilder().setProductDetails(d).build()))
        .setObfuscatedAccountId(user).build());
      if (r.getResponseCode() == BillingResponseCode.ITEM_ALREADY_OWNED) restore();
      else if (r.getResponseCode() != BillingResponseCode.OK) say("error");
    });
    return true;
  }

  void deliver(List<Purchase> list, boolean fresh) {
    for (Purchase p : list) {
      if (p.getPurchaseState() == Purchase.PurchaseState.PENDING) { if (fresh) say("pending"); continue; }
      if (p.getPurchaseState() != Purchase.PurchaseState.PURCHASED) continue;
      for (String id : p.getProducts()) try { act.tell(new JSONObject().put("t", "purchase").put("id", id).put("token", p.getPurchaseToken())); } catch (Exception e) { say("error"); }
    }
  }

  /** Paid but not delivered yet (no connection, app closed, pending payment that cleared): delivered on the next start. */
  void restore() {
    run(() -> client.queryPurchasesAsync(QueryPurchasesParams.newBuilder().setProductType(ProductType.INAPP).build(),
      (r, list) -> { if (r.getResponseCode() == BillingResponseCode.OK) deliver(list, false); }));
  }

  /** The server already marked it as used; this refreshes the phone's copy so the same pack can be bought again at once. */
  void finish(String token) {
    if (token == null || token.isEmpty()) return;
    run(() -> client.consumeAsync(ConsumeParams.newBuilder().setPurchaseToken(token).build(), (r, t) -> { }));
  }

  void close() { client.endConnection(); }
}
