package com.minaflix.updatable;

import android.content.Context;
import android.content.SharedPreferences;
import java.util.ArrayList;
import java.util.Collection;
import java.util.HashMap;
import java.util.HashSet;
import java.util.Iterator;
import java.util.LinkedHashMap;
import java.util.Map;
import java.util.regex.Pattern;
import org.json.JSONArray;
import org.json.JSONException;
import org.json.JSONObject;

/** Main-thread model. Lists preserve creation order, titles preserve newest-first order. */
public final class Watchlists {
    private static final String KEY = "snapshot_v1";
    private static final Pattern ID = Pattern.compile("[0-9]{6,11}");
    private final SharedPreferences prefs;
    private final LinkedHashMap<String, ArrayList<String>> groups = new LinkedHashMap<>();
    private final HashMap<String, String> labels = new HashMap<>();
    private final HashSet<String> watched = new HashSet<>();
    private String current;

    public Watchlists(Context context) {
        prefs = context.getSharedPreferences("plus_watchlists", Context.MODE_PRIVATE);
        String raw = prefs.getString(KEY, "");
        if (!raw.isEmpty()) {
            try {
                restore(new JSONObject(raw));
            } catch (JSONException ignored) {
                groups.clear();
                labels.clear();
                watched.clear();
            }
        }
        if (groups.isEmpty()) groups.put("أفلامي", new ArrayList<>());
        if (!groups.containsKey(current)) current = groups.keySet().iterator().next();
    }

    private static boolean valid(String id) {
        return id != null && ID.matcher(id).matches();
    }

    private static String trimmed(String input) {
        if (input == null) return "";
        int start = 0, end = input.length();
        while (start < end && space(input.charAt(start))) ++start;
        while (end > start && space(input.charAt(end - 1))) --end;
        return input.substring(start, end);
    }

    private static boolean space(char c) {
        return Character.isWhitespace(c) || Character.isSpaceChar(c);
    }

    private static boolean validName(String name) {
        if (name.isEmpty() || name.codePointCount(0, name.length()) > 32) return false;
        for (int i = 0; i < name.length(); ++i) {
            if (Character.isISOControl(name.charAt(i))) return false;
        }
        return true;
    }

    public ArrayList<String> lists() { return new ArrayList<>(groups.keySet()); }
    public String active() { return current; }
    public ArrayList<String> ids() { return new ArrayList<>(groups.get(current)); }
    public boolean contains(String id) { return valid(id) && groups.get(current).contains(id); }
    public String label(String id) { return valid(id) ? labels.getOrDefault(id, "") : ""; }
    public boolean seen(String id) { return valid(id) && watched.contains(id); }

    public void select(String name) {
        String next = trimmed(name);
        if (!next.equals(current) && groups.containsKey(next)) {
            current = next;
            save();
        }
    }

    public boolean create(String name) {
        String next = trimmed(name);
        if (!validName(next) || groups.containsKey(next)) return false;
        groups.put(next, new ArrayList<>());
        current = next;
        save();
        return true;
    }

    public boolean rename(String name) {
        String next = trimmed(name);
        if (!validName(next)) return false;
        if (next.equals(current)) return true;
        if (groups.containsKey(next)) return false;
        LinkedHashMap<String, ArrayList<String>> old = new LinkedHashMap<>(groups);
        groups.clear();
        for (Map.Entry<String, ArrayList<String>> entry : old.entrySet()) {
            String key = entry.getKey();
            groups.put(key.equals(current) ? next : key, entry.getValue());
        }
        current = next;
        save();
        return true;
    }

    public boolean delete() {
        if (groups.size() <= 1) return false;
        groups.remove(current);
        current = groups.keySet().iterator().next();
        HashSet<String> keep = new HashSet<>();
        for (ArrayList<String> list : groups.values()) keep.addAll(list);
        labels.keySet().retainAll(keep);
        watched.retainAll(keep);
        save();
        return true;
    }

    public boolean add(String id, String label) {
        if (!valid(id) || contains(id)) return false;
        groups.get(current).add(0, id);
        String value = trimmed(label);
        if (!value.isEmpty()) labels.put(id, value);
        save();
        return true;
    }

    /** Keep the order the user pasted and write the merged list in a single update. */
    public int addMany(Collection<String> source) {
        ArrayList<String> old=groups.get(current);
        HashSet<String> unique=new HashSet<>(old);
        ArrayList<String> batch=new ArrayList<>();
        for(String id:source) if(valid(id)&&unique.add(id)) batch.add(id);
        if(!batch.isEmpty()){old.addAll(0,batch);save();}
        return batch.size();
    }

    private boolean member(String id) {
        for (ArrayList<String> list : groups.values()) if (list.contains(id)) return true;
        return false;
    }

    public boolean remove(String id) {
        if (!valid(id) || !groups.get(current).remove(id)) return false;
        if (!member(id)) {
            labels.remove(id);
            watched.remove(id);
        }
        save();
        return true;
    }

    public void setSeen(String id, boolean seen) {
        if (!valid(id) || !member(id)) return;
        boolean changed = seen ? watched.add(id) : watched.remove(id);
        if (changed) save();
    }

    private void save() {
        try {
            JSONArray all = new JSONArray();
            for (Map.Entry<String, ArrayList<String>> entry : groups.entrySet()) {
                all.put(new JSONObject().put("name", entry.getKey()).put("ids", new JSONArray(entry.getValue())));
            }
            JSONObject snapshot = new JSONObject().put("active", current).put("lists", all)
                .put("labels", new JSONObject(labels)).put("watched", new JSONArray(watched));
            prefs.edit().putString(KEY, snapshot.toString()).apply();
        } catch (JSONException impossible) {
            throw new IllegalStateException(impossible);
        }
    }

    private void restore(JSONObject snapshot) throws JSONException {
        JSONArray all = snapshot.getJSONArray("lists");
        HashSet<String> present = new HashSet<>();
        for (int i = 0; i < all.length(); ++i) {
            JSONObject group = all.optJSONObject(i);
            if (group == null) continue;
            String name = trimmed(group.optString("name", ""));
            if (!validName(name) || groups.containsKey(name)) continue;
            ArrayList<String> items = new ArrayList<>();
            JSONArray ids = group.optJSONArray("ids");
            HashSet<String> unique = new HashSet<>();
            if (ids != null) for (int j = 0; j < ids.length(); ++j) {
                String id = ids.optString(j, "");
                if (valid(id) && unique.add(id)) {
                    items.add(id);
                    present.add(id);
                }
            }
            groups.put(name, items);
        }
        JSONObject captions = snapshot.optJSONObject("labels");
        if (captions != null) {
            for (Iterator<String> it = captions.keys(); it.hasNext();) {
                String id = it.next();
                if (present.contains(id)) labels.put(id, captions.optString(id, ""));
            }
        }
        JSONArray flags = snapshot.optJSONArray("watched");
        if (flags != null) for (int i = 0; i < flags.length(); ++i) {
            String id = flags.optString(i, "");
            if (present.contains(id)) watched.add(id);
        }
        current = snapshot.optString("active", "");
    }
}
