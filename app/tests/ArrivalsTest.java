import com.infobus.live.logic.Arrivals;
import com.infobus.live.logic.Arrivals.Info;
import com.infobus.live.logic.Arrivals.Info;

import java.util.ArrayList;
import java.util.List;

public final class ArrivalsTest {
    // A north-south line: forward runs south (index 0 = north terminus), backward runs north.
    static List<Arrivals.Stop> line(boolean forward) {
        List<Arrivals.Stop> l = new ArrayList<Arrivals.Stop>();
        for (int i = 0; i < 6; i++) l.add(new Arrivals.Stop((forward ? "F" : "B") + i, (forward ? "F" : "B") + i, forward ? 53.30 - i * 0.01 : 53.25 + i * 0.01, 69.38, forward));
        return l;   // forward: decreasing latitude = heading south
    }
    static Arrivals.Bus bus(double lat, double heading, double speed) { return new Arrivals.Bus(lat, 69.38, (float) heading, speed); }

    public static void main(String[] a) {
        List<Arrivals.Stop> fwd = line(true), bwd = line(false);
        // 1. a bus heading south (180°) between F1 and F2 with a user at F4: travelling the forward list toward the user
        Info i1 = Arrivals.evaluate(fwd, bwd, bus(53.285, 180, 20), 53.27, 69.38, null);
        T.check(i1.dir == fwd, "southbound bus uses the forward list");
        T.eq(i1.yourStop.name, "F3", "your stop is the one on the bus's path nearest to you");
        T.eq(i1.stopsAway, 2, "stops away counts only along the bus's path (F1 → F3)");
        T.check(!i1.passed, "the bus is coming");
        // 2. a bus heading north (0°) at the same place: it is on the backward list, going away from a user further south
        Info i2 = Arrivals.evaluate(fwd, bwd, bus(53.285, 0, 20), 53.27, 69.38, null);
        T.check(i2.dir == bwd, "northbound bus uses the backward list");
        T.check(i2.passed, "northbound bus has passed a user who is south of it");
        // 3. the server's reverse flag wins over geometry: a stationary bus at the northern terminus (F0 == B5), user at F2
        Info i3 = Arrivals.evaluate(fwd, bwd, bus(53.30, 0, 0), 53.28, 69.38, Boolean.FALSE);
        T.check(i3.dir == fwd && !i3.passed && i3.stopsAway == 2, "reverse=false → forward list, 2 stops to your stop");
        Info i4 = Arrivals.evaluate(fwd, bwd, bus(53.30, 0, 0), 53.28, 69.38, Boolean.TRUE);
        T.check(i4.dir == bwd && i4.passed, "reverse=true → backward list: the bus is leaving, already passed");
        // 4. stationary bus with no hint at a terminus: direction is uncertain, and must not claim a precise stop count
        Info i5 = Arrivals.evaluate(fwd, bwd, bus(53.30, 0, 0), 53.28, 69.38, null);
        T.check(i5.uncertain, "stationary bus at a terminus without a hint → uncertain");
        // 5. heading perpendicular to the line (bus in a depot loop) → uncertain
        Info i6 = Arrivals.evaluate(fwd, bwd, bus(53.285, 90, 10), 53.27, 69.38, null);
        T.check(i6.uncertain, "bus heading across the line → uncertain");
        // 6. your stop is never the opposite platform: user at B-list coordinates only → still a stop of the bus's list
        Info i7 = Arrivals.evaluate(fwd, bwd, bus(53.285, 180, 20), 53.26, 69.37, null);
        T.check(i7.dir == fwd && i7.yourStop.forward, "your stop belongs to the direction the bus travels");
        T.eq(i7.stopsAway, 3, "F4 is 3 stops from a bus counted at F1");
        T.eq(Arrivals.eta(fwd, 1, 4, 20) > 0, true, "eta along the chain is positive");
        T.done("ArrivalsTest");
    }
}
