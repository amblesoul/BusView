package com.infobus.live;

import android.app.Application;
import android.content.Context;
import android.os.Handler;
import android.os.Looper;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;

/** Process-wide singletons: context, main-thread handler, IO pool, preferences and cached state. */
public final class App extends Application {
    public static Context ctx;
    public static Handler main = new Handler(Looper.getMainLooper());
    public static ExecutorService io = Executors.newFixedThreadPool(6);
    public static Store store;
    public static State state = new State();

    /** Live session state, touched only from the main thread. */
    public static final class State {
        public java.util.List<Model.Country> countries = new java.util.ArrayList<>();
        public java.util.List<Model.City> cities = new java.util.ArrayList<>();
        public Model.City city;
        public String cityMessage;
        public java.util.List<Model.Route> routes = new java.util.ArrayList<>();
        public java.util.HashMap<Integer, Model.Route> routeById = new java.util.HashMap<>();
        public java.util.Map<Integer, java.util.List<Model.Station>> stationsByRoute = new java.util.HashMap<>();
        public java.util.List<Model.Station> allStations;
        public long routesLoadedAt;
        public boolean loadingRoutes;

        public java.util.List<Model.Station> stations(int routeId) {
            return stationsByRoute.get(routeId);
        }
    }

    @Override public void onCreate() {
        super.onCreate();
        ctx = this;
        store = new Store(this);
        store.migrate();
        Theme.init(this);
        CrashReporter.install(this);
        UpdateInstall.register(this);
        main.postDelayed(new Runnable() { @Override public void run() { CrashReporter.flush(App.this); } }, 3000);
    }
}
