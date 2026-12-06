package com.infobus.live;


/** Shared state for the "plan trip by tapping stops on the map" flow. */
public final class TripPlan {
    /** The stop the user chose as the trip origin (null = not planning). */
    public static Model.Station from;
    /** True while waiting for the user to tap the destination on the map. */
    public static boolean waitingForDestination;
    /** Set when the Trip tab should pre-fill From on its next onShow(). */
    public static boolean pendingFromFill;
    private TripPlan() {}
    public static void start(Model.Station s) { from = s; waitingForDestination = true; pendingFromFill = true; }
    public static void cancel() { from = null; waitingForDestination = false; pendingFromFill = false; }
    public static boolean active() { return from != null || waitingForDestination; }
}
