package com.infobus.live;

import android.content.Context;
import android.content.SharedPreferences;
import com.infobus.live.logic.FriendList;
import com.infobus.live.logic.Identity;
import java.util.HashMap;
import java.util.Map;

/** Everything Friends keeps on this phone: identity, the friend list (with keys), and the sharing switch. */
public final class FriendsStore {
    private static final String PREFS = "busview_friends";
    private static FriendsStore inst;

    public static synchronized FriendsStore get() {
        if (inst == null) inst = new FriendsStore(App.ctx);
        return inst;
    }

    private final SharedPreferences p;
    private final FriendList friends;
    private Identity identity;
    /** Set when the user pressed Stop in the notification/banner: no sharing until the next app launch. */
    private static boolean pausedThisLaunch = false;
    /** Set when the relay said "quota": no uploads for a while. */
    static long backoffUntil = 0;

    private FriendsStore(Context c) {
        p = c.getSharedPreferences(PREFS, Context.MODE_PRIVATE);
        Map<String, String> m = new HashMap<String, String>();
        for (Map.Entry<String, ?> e : p.getAll().entrySet()) if (e.getValue() instanceof String) m.put(e.getKey(), (String) e.getValue());
        identity = Identity.load(m);
        identity.save(m);
        SharedPreferences.Editor ed = p.edit();
        for (Map.Entry<String, String> e : m.entrySet()) ed.putString(e.getKey(), e.getValue());
        ed.apply();
        friends = FriendList.parse(p.getString("friends", null));
    }

    public Identity identity() { return identity; }
    public FriendsApi api() { return new FriendsApi(identity.token); }

    public FriendList friends() { return friends; }
    public void saveFriends() { p.edit().putString("friends", friends.toJson()).apply(); }

    public boolean sharingEnabled() { return p.getBoolean("sharing", false); }
    public void setSharingEnabled(boolean v) { p.edit().putBoolean("sharing", v).apply(); if (v) pausedThisLaunch = false; }
    public static boolean pausedThisLaunch() { return pausedThisLaunch; }
    public static void pauseThisLaunch() { pausedThisLaunch = true; }
    public static void resumeThisLaunch() { pausedThisLaunch = false; }

    public void setName(String n) {
        identity.setName(n);
        Map<String, String> m = new HashMap<String, String>();
        identity.save(m);
        SharedPreferences.Editor ed = p.edit();
        for (Map.Entry<String, String> e : m.entrySet()) ed.putString(e.getKey(), e.getValue());
        ed.apply();
    }
}
