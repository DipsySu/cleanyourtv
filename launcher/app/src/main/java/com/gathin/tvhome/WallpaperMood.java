package com.gathin.tvhome;

import java.io.File;
import java.time.LocalDate;
import java.time.ZoneId;
import java.util.ArrayList;
import java.util.Collections;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;

import org.json.JSONArray;
import org.json.JSONObject;

/** Selects a local wallpaper group from the time of day without using the network. */
final class WallpaperMood {
    static final String MORNING = "morning", EVENING = "evening", NIGHT = "night";
    static final String[] ALL = {MORNING, EVENING, NIGHT};
    static final int DEFAULT_SUNRISE = 7 * 60, DEFAULT_SUNSET = 18 * 60 + 30;
    private static final int NOON = 12 * 60, DUSK_MINUTES = 30;

    private WallpaperMood() { }

    static String timeOfDay(int minute, int sunrise, int sunset) {
        if (minute >= sunrise && minute < NOON) return MORNING;
        if (minute >= NOON && minute < sunset + DUSK_MINUTES) return EVENING;
        return NIGHT;
    }

    static int[] sun(LocalDate day, String latitude, String longitude, ZoneId zone) {
        int[] times = null;
        try {
            if (!latitude.trim().isEmpty() && !longitude.trim().isEmpty()) {
                double lat = Double.parseDouble(latitude.trim()), lon = Double.parseDouble(longitude.trim());
                if (Math.abs(lat) <= 90 && Math.abs(lon) <= 180) times = Sun.riseAndSet(day, lat, lon, zone);
            }
        } catch (NumberFormatException ignored) {
            // Use stable offline defaults when the optional location cannot be read.
        }
        return times != null ? times : new int[]{DEFAULT_SUNRISE, DEFAULT_SUNSET};
    }

    /** Retains the collection order and falls back to the full collection for an unavailable group. */
    static List<File> select(List<File> all, Map<String, Set<String>> groups, String mood) {
        Set<String> names = groups.get(mood);
        if (names == null) return all;
        List<File> group = new ArrayList<>();
        for (File file : all) if (names.contains(file.getName())) group.add(file);
        return group.isEmpty() ? all : group;
    }

    /** Parses a legacy or package object after its wallpapers directory has been resolved. */
    static Map<String, Set<String>> parse(JSONObject object, List<File> wallpapers) {
        if (!valid(object, wallpapers)) return Collections.emptyMap();
        Map<String, Set<String>> groups = new HashMap<>();
        for (String mood : ALL) {
            JSONArray entries = object.optJSONArray(mood);
            if (entries == null) continue;
            Set<String> names = new HashSet<>();
            for (int i = 0; i < entries.length(); i++) names.add(entries.optString(i));
            groups.put(mood, Collections.unmodifiableSet(names));
        }
        return Collections.unmodifiableMap(groups);
    }

    /** Strict package validation used by ThemeStore before a ZIP becomes visible. */
    static boolean valid(Object value, File directory) {
        return value instanceof JSONObject && valid((JSONObject) value,
                WallpaperRotation.images(directory == null ? null : new File(directory, "wallpapers")));
    }

    private static boolean valid(JSONObject object, List<File> wallpapers) {
        if (object == null || object.length() == 0 || wallpapers.isEmpty()) return false;
        Set<String> available = new HashSet<>();
        for (File wallpaper : wallpapers) available.add(wallpaper.getName());
        for (java.util.Iterator<String> keys = object.keys(); keys.hasNext();) {
            String mood = keys.next();
            if (!MORNING.equals(mood) && !EVENING.equals(mood) && !NIGHT.equals(mood)) return false;
            JSONArray entries = object.optJSONArray(mood);
            if (entries == null || entries.length() == 0) return false;
            Set<String> seen = new HashSet<>();
            for (int i = 0; i < entries.length(); i++) {
                Object entry = entries.opt(i);
                if (!(entry instanceof String) || !available.contains(entry) || !seen.add((String) entry)) return false;
            }
        }
        return true;
    }
}
