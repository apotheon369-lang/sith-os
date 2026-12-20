package com.sith.os;

import java.util.HashMap;
import java.util.HashSet;
import java.util.Map;
import java.util.Set;

/** Which apps the user put in another folder of the library. auto: app key to the folder it sorts into by itself; moved: app key to the folder the user chose. */
final class AppLibraryMoves {
    /** Apps the plus of a folder lists: those of other folders, and those the user added to this one. */
    static Set<String> offered(Map<String, String> auto, Map<String, String> moved, String folder) {
        Set<String> out = new HashSet<>();
        for (Map.Entry<String, String> e : auto.entrySet()) {
            String now = moved.containsKey(e.getKey()) ? moved.get(e.getKey()) : e.getValue();
            if (!folder.equals(now) || !folder.equals(e.getValue())) out.add(e.getKey());
        }
        return out;
    }
    /** The moves after the user ticked these apps for a folder; an unticked app goes back to its own folder. */
    static Map<String, String> apply(Map<String, String> auto, Map<String, String> moved, String folder, Set<String> ticked) {
        Map<String, String> out = new HashMap<>(moved);
        for (String k : offered(auto, moved, folder)) {
            if (ticked.contains(k)) { if (folder.equals(auto.get(k))) out.remove(k); else out.put(k, folder); }
            else if (folder.equals(moved.get(k))) out.remove(k);
        }
        return out;
    }
    private AppLibraryMoves() {}
}
