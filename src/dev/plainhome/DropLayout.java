package dev.plainhome;

import android.graphics.Rect;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

/** Keep unaffected positions fixed, then find the closest free rectangle for each overlap. */
final class DropLayout {
    static Map<Integer, Rect> place(Map<Integer, Rect> original, int active, Rect target, int rowsPerPage) {
        Map<Integer, Rect> result = new LinkedHashMap<>();
        result.put(active, new Rect(target));
        List<Integer> displaced = new ArrayList<>();
        for (Map.Entry<Integer, Rect> entry : original.entrySet()) {
            if (entry.getKey() == active) continue;
            if (Rect.intersects(entry.getValue(), target)) displaced.add(entry.getKey());
            else result.put(entry.getKey(), entry.getValue());
        }
        for (int id : displaced) {
            Rect before = original.get(id);
            Rect candidate = new Rect(before);
            search:
            for (int distance = 1; ; distance++) {
                for (int x = 0; x + before.width() <= WidgetBoard.COLUMNS; x++) {
                    int dy = distance - Math.abs(x - before.left);
                    if (dy < 0) continue;
                    for (int sign = 1; sign >= -1; sign -= 2) {
                        int y = before.top + sign * dy;
                        if (y < 0 || y % rowsPerPage + before.height() > rowsPerPage) continue;
                        candidate.offsetTo(x, y);
                        boolean free = true;
                        for (Rect occupied : result.values()) {
                            if (Rect.intersects(candidate, occupied)) { free = false; break; }
                        }
                        if (free) break search;
                    }
                }
            }
            result.put(id, candidate);
        }
        return result;
    }
}
