package com.infobus.live;

import java.util.HashMap;
import java.util.Map;

/** Cyrillic → Latin transliteration for stop/route names in English mode. */
public final class Translit {
    private Translit() {}

    private static final Map<Character, String> MAP = new HashMap<Character, String>();
    static {
        String[][] pairs = {
                {"а", "a"}, {"б", "b"}, {"в", "v"}, {"г", "g"}, {"д", "d"}, {"е", "e"}, {"ё", "yo"}, {"ж", "zh"}, {"з", "z"},
                {"и", "i"}, {"й", "y"}, {"к", "k"}, {"л", "l"}, {"м", "m"}, {"н", "n"}, {"о", "o"}, {"п", "p"}, {"р", "r"},
                {"с", "s"}, {"т", "t"}, {"у", "u"}, {"ф", "f"}, {"х", "kh"}, {"ц", "ts"}, {"ч", "ch"}, {"ш", "sh"}, {"щ", "shch"},
                {"ъ", ""}, {"ы", "y"}, {"ь", ""}, {"э", "e"}, {"ю", "yu"}, {"я", "ya"},
                // Kazakh letters
                {"ә", "a"}, {"ғ", "g"}, {"қ", "k"}, {"ң", "n"}, {"ө", "o"}, {"ұ", "u"}, {"ү", "u"}, {"һ", "h"}, {"і", "i"},
        };
        for (String[] p : pairs) {
            char lower = p[0].charAt(0);
            MAP.put(lower, p[1]);
            String up = p[1].isEmpty() ? "" : Character.toUpperCase(p[1].charAt(0)) + p[1].substring(1);
            MAP.put(Character.toUpperCase(lower), up);
        }
    }

    private static boolean vowel(char c) {
        c = Character.toLowerCase(c);
        return "аеёиоуыэюяәөүі".indexOf(c) >= 0;
    }

    /** Transliterates Cyrillic; Latin text passes through unchanged. */
    public static String t(String s) {
        if (s == null) return "";
        if (App.store != null && !"en".equals(App.store.lang())) return s;
        StringBuilder out = new StringBuilder(s.length() + 8);
        for (int i = 0; i < s.length(); i++) {
            char c = s.charAt(i);
            String m = MAP.get(c);
            if (m == null) { out.append(c); continue; }
            // е → ye at the start, after a vowel or a soft/hard sign
            if ((c == 'е' || c == 'Е') && (i == 0 || vowel(s.charAt(i - 1)) || s.charAt(i - 1) == 'ь' || s.charAt(i - 1) == 'ъ' || s.charAt(i - 1) == 'Ь')) {
                out.append(c == 'е' ? "ye" : "Ye");
            } else out.append(m);
        }
        return out.toString();
    }
}
