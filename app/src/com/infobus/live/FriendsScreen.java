package com.infobus.live;

import android.Manifest;
import android.app.Activity;
import android.content.Context;
import android.content.pm.PackageManager;
import android.content.res.ColorStateList;
import android.os.Build;
import android.os.Handler;
import android.os.Looper;
import android.text.InputType;
import android.view.Gravity;
import android.view.View;
import android.view.inputmethod.InputMethodManager;
import android.widget.EditText;
import android.widget.FrameLayout;
import android.widget.ImageView;
import android.widget.LinearLayout;
import android.widget.TextView;
import com.infobus.live.logic.B64;
import com.infobus.live.logic.Config;
import com.infobus.live.logic.Crypto;
import com.infobus.live.logic.FriendList;
import com.infobus.live.logic.MiniJson;
import com.infobus.live.logic.Pairing;
import org.json.JSONArray;
import org.json.JSONObject;
import java.security.KeyPair;
import java.security.PublicKey;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import javax.crypto.SecretKey;

/** Friends tab: profile name, sharing switch, pairing (code in / code out), friend list with live positions. */
public final class FriendsScreen extends Screen {
    private final LinearLayout list;
    private final Handler handler = new Handler(Looper.getMainLooper());
    private boolean visible;
    private String myCode;
    private long myCodeExpires;
    private int pendingShown = -1;
    private final Runnable poll = new Runnable() {
        @Override public void run() {
            if (!visible) return;
            refreshRemote();
            handler.postDelayed(this, myCode != null ? 5000 : 30000);
        }
    };

    public FriendsScreen(Context c) {
        super(c);
        content.setPadding(dp(12), dp(2), dp(12), dp(12));
        list = Ui.col(c);
        content.addView(list);
    }

    @Override public void onShow() {
        visible = true;
        render();
        refreshRemote();
        handler.postDelayed(poll, 4000);
    }
    @Override public void onHide() { visible = false; handler.removeCallbacks(poll); }
    @Override public void refresh() { if (visible) render(); }

    // ---------------- rendering ----------------
    private void render() {
        Theme t = Theme.get();
        list.removeAllViews();
        FriendsStore st = FriendsStore.get();
        final FriendList friends = st.friends();

        // profile + sharing
        LinearLayout me = Ui.col(getContext());
        me.setPadding(dp(14), dp(12), dp(14), dp(12));
        Ui.card(me, t.surface, 18, 1);
        LinearLayout nameRow = Ui.row(getContext());
        nameRow.setGravity(Gravity.CENTER_VERTICAL);
        FrameLayout av = new FrameLayout(getContext());
        av.setBackground(Ui.rounded(t.primaryContainer, 20));
        TextView initial = Ui.text(getContext(), st.identity().name().substring(0, 1).toUpperCase(), 18, Ui.MEDIUM, t.onPrimaryContainer);
        av.addView(initial, new FrameLayout.LayoutParams(-2, -2, Gravity.CENTER));
        nameRow.addView(av, new LinearLayout.LayoutParams(dp(44), dp(44)));
        LinearLayout nameCol = Ui.col(getContext());
        nameCol.addView(Ui.text(getContext(), st.identity().name(), 16, Ui.MEDIUM, t.onSurface));
        nameCol.addView(Ui.text(getContext(), "Your name · tap to change", 12, Ui.REGULAR, t.onSurfaceVariant));
        LinearLayout.LayoutParams ncp = new LinearLayout.LayoutParams(0, -2, 1f); ncp.leftMargin = dp(12);
        nameRow.addView(nameCol, ncp);
        nameRow.setPadding(dp(4), dp(4), dp(4), dp(4));
        nameRow.setBackground(Ui.ripple(t.surface, 12));
        nameRow.setClickable(true);
        nameRow.setOnClickListener(new View.OnClickListener() { @Override public void onClick(View v) { editName(); } });
        me.addView(nameRow);

        LinearLayout shareRow = Ui.row(getContext());
        shareRow.setGravity(Gravity.CENTER_VERTICAL);
        shareRow.setPadding(dp(4), dp(10), dp(4), dp(2));
        LinearLayout shareCol = Ui.col(getContext());
        shareCol.addView(Ui.text(getContext(), "Share my location with friends", 14, Ui.MEDIUM, t.onSurface));
        String state = !st.sharingEnabled() ? "Off — turn on to let friends see where you are"
                : ShareService.running() ? "On · a notification shows while sharing · Stop any time"
                : !ShareService.hasPermission(getContext()) ? "On, but location is not allowed in the background" : "On · starting…";
        shareCol.addView(Ui.text(getContext(), state, 12, Ui.REGULAR, t.onSurfaceVariant));
        shareRow.addView(shareCol, new LinearLayout.LayoutParams(0, -2, 1f));
        android.widget.Switch sw = new android.widget.Switch(getContext());
        sw.setChecked(st.sharingEnabled());
        sw.setThumbTintList(ColorStateList.valueOf(t.onPrimary));
        sw.setTrackTintList(ColorStateList.valueOf(t.primary));
        sw.setOnCheckedChangeListener(new android.widget.CompoundButton.OnCheckedChangeListener() {
            @Override public void onCheckedChanged(android.widget.CompoundButton b, boolean on) { if (on) turnOn(); else { FriendsStore.get().setSharingEnabled(false); ShareService.stopSharing(getContext(), false); render(); } }
        });
        shareRow.addView(sw);
        me.addView(shareRow);
        list.addView(me);

        // pending pairing requests
        for (final JSONObject req : pending) {
            LinearLayout card = Ui.col(getContext());
            card.setPadding(dp(14), dp(12), dp(14), dp(12));
            LinearLayout.LayoutParams cp = new LinearLayout.LayoutParams(LinearLayout.LayoutParams.MATCH_PARENT, -2); cp.topMargin = dp(8);
            Ui.card(card, t.primaryContainer, 18, 0);
            card.addView(Ui.text(getContext(), req.optString("fromName") + " wants to pair on BusView", 15, Ui.MEDIUM, t.onPrimaryContainer));
            TextView hint = Ui.text(getContext(), "If you accept, you can see each other's location while sharing is on.", 12, Ui.REGULAR, t.onPrimaryContainer);
            LinearLayout.LayoutParams hp = new LinearLayout.LayoutParams(-2, -2); hp.topMargin = dp(2); hp.bottomMargin = dp(8);
            card.addView(hint, hp);
            LinearLayout btns = Ui.row(getContext());
            TextView acc = Ui.chip(getContext(), "Accept", R.drawable.ic_star);
            acc.setOnClickListener(new View.OnClickListener() { @Override public void onClick(View v) { accept(req); } });
            TextView dec = Ui.chip(getContext(), "Decline", R.drawable.ic_close);
            dec.setOnClickListener(new View.OnClickListener() { @Override public void onClick(View v) { decline(req); } });
            btns.addView(acc, new LinearLayout.LayoutParams(0, -2, 1f));
            LinearLayout.LayoutParams dp2 = new LinearLayout.LayoutParams(0, -2, 1f); dp2.leftMargin = dp(8);
            btns.addView(dec, dp2);
            card.addView(btns);
            list.addView(card, cp);
        }

        // friends
        TextView head = Ui.text(getContext(), friends.isEmpty() ? "No friends yet" : "Friends · " + friends.size(), 18, Ui.SERIF, t.onSurface);
        LinearLayout.LayoutParams hp = new LinearLayout.LayoutParams(-2, -2); hp.topMargin = dp(14); hp.bottomMargin = dp(2); hp.leftMargin = dp(4);
        list.addView(head, hp);
        for (final FriendList.Friend f : friends.all()) {
            LinearLayout card = Ui.row(getContext());
            card.setGravity(Gravity.CENTER_VERTICAL);
            card.setPadding(dp(12), dp(10), dp(12), dp(10));
            LinearLayout.LayoutParams cp = new LinearLayout.LayoutParams(LinearLayout.LayoutParams.MATCH_PARENT, -2); cp.topMargin = dp(6);
            Ui.card(card, t.surface, 18, 1);
            FrameLayout ring = new FrameLayout(getContext());
            ring.setBackground(Ui.rounded(0xFF5F7A63, 22));
            FrameLayout inner = new FrameLayout(getContext());
            inner.setBackground(Ui.rounded(0xFFF4F1DE, 18));
            ring.addView(inner, new FrameLayout.LayoutParams(dp(36), dp(36), Gravity.CENTER));
            TextView ini = Ui.text(getContext(), f.name.isEmpty() ? "?" : f.name.substring(0, 1).toUpperCase(), 15, Ui.MEDIUM, 0xFF0D1B2A);
            ring.addView(ini, new FrameLayout.LayoutParams(-2, -2, Gravity.CENTER));
            card.addView(ring, new LinearLayout.LayoutParams(dp(44), dp(44)));
            LinearLayout col = Ui.col(getContext());
            col.addView(Ui.text(getContext(), f.name, 15, Ui.MEDIUM, t.onSurface));
            col.addView(Ui.text(getContext(), status(f), 12, Ui.REGULAR, t.onSurfaceVariant));
            LinearLayout.LayoutParams colp = new LinearLayout.LayoutParams(0, -2, 1f); colp.leftMargin = dp(12);
            card.addView(col, colp);
            ImageView eye = Ui.icon(getContext(), f.showOnMap ? R.drawable.ic_eye : R.drawable.ic_eye_off, t.onSurfaceVariant, 18);
            eye.setPadding(dp(6), dp(6), dp(6), dp(6));
            eye.setBackground(Ui.ripple(t.surface, 14));
            eye.setClickable(true);
            eye.setOnClickListener(new View.OnClickListener() { @Override public void onClick(View v) { f.showOnMap = !f.showOnMap; FriendsStore.get().saveFriends(); render(); } });
            card.addView(eye, new LinearLayout.LayoutParams(dp(36), dp(36)));
            ImageView rm = Ui.icon(getContext(), R.drawable.ic_close, t.onSurfaceVariant, 16);
            rm.setPadding(dp(6), dp(6), dp(6), dp(6));
            rm.setBackground(Ui.ripple(t.surface, 14));
            rm.setClickable(true);
            rm.setOnClickListener(new View.OnClickListener() { @Override public void onClick(View v) { remove(f); } });
            LinearLayout.LayoutParams rmp = new LinearLayout.LayoutParams(dp(36), dp(36)); rmp.leftMargin = dp(2);
            card.addView(rm, rmp);
            list.addView(card, cp);
        }
        if (friends.isEmpty()) {
            LinearLayout e = Widgets.emptyState(getContext(), R.drawable.ic_people, "Pair with a friend", "Show them your 6-digit code, or enter theirs. Pairing is by mutual consent; either of you can remove the other at any time.");
            list.addView(e);
        }

        // actions
        LinearLayout actions = Ui.row(getContext());
        actions.setGravity(Gravity.CENTER_VERTICAL);
        LinearLayout.LayoutParams ap = new LinearLayout.LayoutParams(-2, -2); ap.topMargin = dp(12);
        TextView add = Ui.chip(getContext(), "Add a friend", R.drawable.ic_star_off);
        add.setBackground(Ui.rippleOver(Ui.outlined(t.primary, 15, t.primary, 1f), 15)); add.setTextColor(t.onPrimary);
        add.setCompoundDrawablesRelative(Ui.scaledIcon(R.drawable.ic_star_off, t.onPrimary, 14), null, null, null);
        add.setOnClickListener(new View.OnClickListener() { @Override public void onClick(View v) { addFriend(); } });
        actions.addView(add, new LinearLayout.LayoutParams(0, -2, 1f));
        if (myCode != null && myCodeExpires < System.currentTimeMillis()) myCode = null;
        TextView code = Ui.chip(getContext(), myCode != null ? "My code " + myCode : "Show my code", R.drawable.ic_info);
        code.setOnClickListener(new View.OnClickListener() { @Override public void onClick(View v) { showCode(); } });
        LinearLayout.LayoutParams cp2 = new LinearLayout.LayoutParams(0, -2, 1f); cp2.leftMargin = dp(8);
        actions.addView(code, cp2);
        list.addView(actions, ap);
    }

    private static String status(FriendList.Friend f) {
        if (f.paused) return "Sharing paused";
        if (f.t <= 0) return "No location yet — they haven't shared";
        long age = System.currentTimeMillis() - f.t;
        if (!Crypto.fresh(f.t, System.currentTimeMillis())) return "Last seen " + Widgets.time(f.t);
        String s = age < 90000 ? "Now" : age < 600000 ? (age / 60000) + " min ago" : "Last seen " + Widgets.time(f.t);
        android.location.Location me = Loc.last(App.ctx);
        if (me != null) s += " · " + Loc.meters(Model.dist(me.getLatitude(), me.getLongitude(), f.lat, f.lon)) + " away";
        return s;
    }

    // ---------------- remote ----------------
    private final List<JSONObject> pending = new ArrayList<>();

    void refreshRemote() {
        final FriendsStore st = FriendsStore.get();
        final FriendsApi api = st.api();
        api.register(st.identity().id, st.identity().name(), new FriendsApi.Cb() { @Override public void done(Object res, Exception err) {} });
        api.pending(new FriendsApi.Cb() {
            @Override public void done(Object res, Exception err) {
                pending.clear();
                if (res instanceof JSONArray) {
                    JSONArray a = (JSONArray) res;
                    for (int i = 0; i < a.length(); i++) pending.add(a.optJSONObject(i));
                }
                int sig = 0;
                for (JSONObject r : pending) sig = sig * 31 + (int) r.optLong("id");
                if (sig != pendingShown && !pending.isEmpty() && visible) { pendingShown = sig; render(); }
            }
        });
        api.outcomes(new FriendsApi.Cb() {
            @Override public void done(Object res, Exception err) {
                if (!(res instanceof JSONArray)) return;
                JSONArray a = (JSONArray) res;
                boolean changed = false;
                for (int i = 0; i < a.length(); i++) {
                    JSONObject r = a.optJSONObject(i);
                    if (r == null) continue;
                    String status = r.optString("status"), toId = r.optString("toUserId");
                    String privB64 = App.ctx.getSharedPreferences("busview_friends", Context.MODE_PRIVATE).getString("eph:" + r.optLong("id"), null);
                    if (privB64 == null) continue;
                    if ("accepted".equals(status) && st.friends().get(toId) == null) {
                        try {
                            KeyPair kp = new KeyPair(Crypto.pubFromB64(privB64.split("\\|")[1]), Crypto.privFromB64(privB64.split("\\|")[0]));
                            PublicKey other = Crypto.pubFromB64(r.optString("ephPub"));
                            String key = Pairing.friendKeyB64(Crypto.ecdhSecret(kp.getPrivate(), other), st.identity().id, toId);
                            FriendList.Friend f = new FriendList.Friend(toId, r.optString("toName").isEmpty() ? "Friend" : r.optString("toName"), key);
                            st.friends().put(f);
                            st.saveFriends();
                            changed = true;
                        } catch (Exception ignore) {}
                    }
                    App.ctx.getSharedPreferences("busview_friends", Context.MODE_PRIVATE).edit().remove("eph:" + r.optLong("id")).apply();
                    if ("declined".equals(status) && visible && host != null) host.toast(r.optString("toName") + " declined the pairing");
                }
                if (changed) { ShareService.sync(getContext()); if (visible) render(); }
            }
        });
        api.friends(new FriendsApi.Cb() {
            @Override public void done(Object res, Exception err) {
                if (!(res instanceof JSONArray)) return;
                boolean changed = false;
                for (String id : new ArrayList<String>(ids())) {
                    boolean still = false;
                    JSONArray a = (JSONArray) res;
                    for (int i = 0; i < a.length(); i++) if (a.optJSONObject(i).optString("userId").equals(id)) still = true;
                    if (!still) { st.friends().remove(id); st.saveFriends(); changed = true; }
                }
                if (changed && visible) render();
            }
            private List<String> ids() { List<String> l = new ArrayList<String>(); for (FriendList.Friend f : st.friends().all()) l.add(f.id); return l; }
        });
        api.fetchLocations(new FriendsApi.Cb() {
            @Override public void done(Object res, Exception err) {
                if (!(res instanceof JSONArray)) return;
                JSONArray a = (JSONArray) res;
                boolean changed = false;
                for (int i = 0; i < a.length(); i++) {
                    JSONObject r = a.optJSONObject(i);
                    FriendList.Friend f = st.friends().get(r.optString("friendId"));
                    if (f == null) continue;
                    try {
                        SecretKey key = Crypto.aesKey(B64.urlDec(f.key));
                        byte[] pt = Crypto.gcmDecrypt(key, r.optString("iv") + ":" + r.optString("ct"));
                        Map<String, Object> m = (Map<String, Object>) MiniJson.parse(new String(pt, "UTF-8"));
                        if (Boolean.TRUE.equals(m.get("paused"))) { f.paused = true; changed = true; continue; }
                        f.lat = MiniJson.num(m.get("lat"), 0); f.lon = MiniJson.num(m.get("lon"), 0);
                        f.acc = (float) MiniJson.num(m.get("acc"), 0); f.t = (long) MiniJson.num(m.get("t"), 0);
                        f.paused = false;
                        changed = true;
                    } catch (Exception ignore) {}
                }
                if (changed) { st.saveFriends(); if (visible) render(); if (MainActivity.instance != null) MainActivity.instance.showFriendsOnMap(); }
            }
        });
    }

    // ---------------- actions ----------------
    private void editName() {
        final EditText e = new EditText(getContext());
        e.setText(FriendsStore.get().identity().name());
        e.setSingleLine(true);
        e.setInputType(InputType.TYPE_CLASS_TEXT | InputType.TYPE_TEXT_FLAG_CAP_SENTENCES);
        new android.app.AlertDialog.Builder(getContext()).setTitle("Your name").setMessage("Shown to friends when you pair.").setView(e)
                .setPositiveButton("Save", new android.content.DialogInterface.OnClickListener() { @Override public void onClick(android.content.DialogInterface d, int w) { FriendsStore.get().setName(e.getText().toString()); FriendsStore.get().api().register(FriendsStore.get().identity().id, FriendsStore.get().identity().name(), new FriendsApi.Cb() { @Override public void done(Object res, Exception err) {} }); render(); } })
                .setNegativeButton("Cancel", null).show();
    }

    private void turnOn() {
        final Activity a = (Activity) getContext();
        if (a.checkSelfPermission(Manifest.permission.ACCESS_FINE_LOCATION) != PackageManager.PERMISSION_GRANTED) {
            explainerThen(new Runnable() { @Override public void run() { a.requestPermissions(new String[]{Manifest.permission.ACCESS_FINE_LOCATION, Manifest.permission.ACCESS_COARSE_LOCATION}, 20); } });
            return;
        }
        if (Build.VERSION.SDK_INT >= 29 && a.checkSelfPermission(Manifest.permission.ACCESS_BACKGROUND_LOCATION) != PackageManager.PERMISSION_GRANTED) {
            explainerThen(new Runnable() { @Override public void run() {
                if (Build.VERSION.SDK_INT >= 30) { try { a.startActivity(new android.content.Intent(android.provider.Settings.ACTION_APPLICATION_DETAILS_SETTINGS, android.net.Uri.parse("package:" + a.getPackageName()))); } catch (Exception ignore) {} }
                else a.requestPermissions(new String[]{Manifest.permission.ACCESS_BACKGROUND_LOCATION}, 21);
            } });
            return;
        }
        FriendsStore.get().setSharingEnabled(true);
        ShareService.sync(getContext());
        render();
    }

    private void explainerThen(final Runnable after) {
        new android.app.AlertDialog.Builder(getContext())
                .setTitle("Share your location with friends")
                .setMessage("Only people you have paired with can see where you are, and only while sharing is on. A notification stays visible the whole time with a Stop button. Stopping never changes your phone's location settings, and your own location keeps showing on your map.")
                .setPositiveButton("Continue", new android.content.DialogInterface.OnClickListener() { @Override public void onClick(android.content.DialogInterface d, int w) { after.run(); } })
                .setNegativeButton("Not now", null).show();
    }

    /** Called from MainActivity after the permission result. */
    void onPermissionResult(boolean granted, int code) {
        if (granted) { if (code == 20 && Build.VERSION.SDK_INT >= 29) turnOn(); else { FriendsStore.get().setSharingEnabled(true); ShareService.sync(getContext()); } }
        else if (host != null) host.toast("Location permission is needed to share");
        render();
    }

    private void showCode() {
        FriendsStore.get().api().requestCode(new FriendsApi.Cb() {
            @Override public void done(Object res, Exception err) {
                if (res instanceof JSONObject) {
                    myCode = ((JSONObject) res).optString("code");
                    myCodeExpires = ((JSONObject) res).optLong("expiresAt");
                    render();
                    new android.app.AlertDialog.Builder(getContext()).setTitle("Your pairing code")
                            .setMessage(myCode + "\n\nValid for 10 minutes. Your friend enters it under Add a friend, then you accept their request.")
                            .setPositiveButton("OK", null).show();
                    handler.removeCallbacks(poll); handler.postDelayed(poll, 4000);
                } else if (host != null) host.toast("Couldn't get a code — try again");
            }
        });
    }

    private void addFriend() {
        final EditText e = new EditText(getContext());
        e.setHint("6-digit code");
        e.setInputType(InputType.TYPE_CLASS_NUMBER);
        e.setSingleLine(true);
        LinearLayout wrap = Ui.col(getContext());
        wrap.setPadding(dp(20), dp(8), dp(20), 0);
        wrap.addView(e);
        final android.app.AlertDialog d = new android.app.AlertDialog.Builder(getContext()).setTitle("Add a friend").setView(wrap)
                .setPositiveButton("Send request", null).setNegativeButton("Cancel", null).create();
        d.show();
        d.getButton(android.app.AlertDialog.BUTTON_POSITIVE).setOnClickListener(new View.OnClickListener() {
            @Override public void onClick(View v) {
                String code = e.getText().toString().trim();
                if (code.length() != 6) { e.setError("Enter the 6 digits your friend shows"); return; }
                d.dismiss();
                sendRequest(code);
            }
        });
        e.requestFocus();
        InputMethodManager imm = (InputMethodManager) getContext().getSystemService(Context.INPUT_METHOD_SERVICE);
        if (imm != null) imm.showSoftInput(e, InputMethodManager.SHOW_IMPLICIT);
    }

    private void sendRequest(String code) {
        final FriendsStore st = FriendsStore.get();
        final KeyPair kp = Crypto.ecdhKeyPair();
        String packed = Crypto.privB64(kp.getPrivate()) + "|" + Crypto.pubB64(kp.getPublic());
        st.api().sendRequest(code, st.identity().name(), Crypto.pubB64(kp.getPublic()), new FriendsApi.Cb() {
            @Override public void done(Object res, Exception err) {
                if (res instanceof JSONObject) {
                    App.ctx.getSharedPreferences("busview_friends", Context.MODE_PRIVATE).edit().putString("eph:" + ((JSONObject) res).optLong("id"), packed).apply();
                    if (host != null) host.toast("Request sent — they need to accept");
                    handler.removeCallbacks(poll); handler.postDelayed(poll, 5000);
                } else if (err != null && err.getMessage() != null && err.getMessage().contains("410")) {
                    if (host != null) host.toast("Code used or expired — ask for a new one");
                } else if (host != null) host.toast("Couldn't send the request");
            }
        });
    }

    private void accept(JSONObject req) {
        final FriendsStore st = FriendsStore.get();
        final long id = req.optLong("id");
        final String fromId = req.optString("fromUserId");
        KeyPair kp = Crypto.ecdhKeyPair();
        try {
            PublicKey other = Crypto.pubFromB64(req.optString("ephPub"));
            final String key = Pairing.friendKeyB64(Crypto.ecdhSecret(kp.getPrivate(), other), st.identity().id, fromId);
            st.api().accept(id, Crypto.pubB64(kp.getPublic()), new FriendsApi.Cb() {
                @Override public void done(Object res, Exception err) {
                    if (res != null) {
                        st.friends().put(new FriendList.Friend(fromId, nameOf(req), key));
                        st.saveFriends();
                        pending.clear();
                        ShareService.sync(getContext());
                        render();
                        if (host != null) host.toast("Paired — you can now see each other while sharing");
                    } else if (host != null) host.toast("Couldn't accept");
                }
            });
        } catch (Exception e) { if (host != null) host.toast("Invalid request"); }
    }

    private String nameOf(JSONObject req) { String n = req.optString("fromName"); return n.isEmpty() ? "Friend" : n; }

    private void decline(JSONObject req) {
        final long id = req.optLong("id");
        FriendsStore.get().api().decline(id, new FriendsApi.Cb() { @Override public void done(Object res, Exception err) { pending.clear(); render(); } });
    }

    private void remove(final FriendList.Friend f) {
        new android.app.AlertDialog.Builder(getContext()).setTitle("Remove " + f.name + "?")
                .setMessage("You won't see each other's location anymore. Either of you can pair again later.")
                .setPositiveButton("Remove", new android.content.DialogInterface.OnClickListener() { @Override public void onClick(android.content.DialogInterface d, int w) {
                    FriendsStore st = FriendsStore.get();
                    st.friends().remove(f.id);
                    st.saveFriends();
                    st.api().remove(f.id, new FriendsApi.Cb() { @Override public void done(Object res, Exception err) {} });
                    ShareService.sync(getContext());
                    render();
                    if (MainActivity.instance != null) MainActivity.instance.showFriendsOnMap();
                } }).setNegativeButton("Cancel", null).show();
    }
}
