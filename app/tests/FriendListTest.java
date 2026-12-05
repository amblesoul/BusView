import com.infobus.live.logic.FriendList;
import com.infobus.live.logic.FriendList.Friend;

public final class FriendListTest {
    public static void main(String[] a) {
        FriendList l = new FriendList();
        T.check(l.isEmpty(), "starts empty");
        l.put(new Friend("b".repeat(32), "Sim Friend", "KEY1"));
        l.put(new Friend("c".repeat(32), "Azaan", "KEY2"));
        String saved = l.toJson();
        FriendList back = FriendList.parse(saved);
        T.eq(back.size(), 2, "round trip keeps both friends");
        T.eq(back.get("b".repeat(32)).name, "Sim Friend", "names survive");
        T.eq(back.get("c".repeat(32)).key, "KEY2", "keys survive");
        T.check(back.get("zzz") == null, "unknown id → null");
        back.get("b".repeat(32)).lat = 53.28; back.get("b".repeat(32)).lon = 69.37; back.get("b".repeat(32)).t = 1700000000000L;
        FriendList again = FriendList.parse(back.toJson());
        T.eq(again.get("b".repeat(32)).lat, 53.28, "last location survives");
        again.remove("c".repeat(32));
        T.eq(again.size(), 1, "remove drops one");
        T.check(FriendList.parse("garbage").isEmpty(), "corrupt json → empty list, no crash");
        T.check(FriendList.parse(null).isEmpty(), "null → empty list");
        T.done("FriendListTest");
    }
}
