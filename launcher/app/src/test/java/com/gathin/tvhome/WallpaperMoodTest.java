package com.gathin.tvhome;

import static org.junit.Assert.assertArrayEquals;
import static org.junit.Assert.assertEquals;

import java.io.File;
import java.time.LocalDate;
import java.time.ZoneId;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.Collections;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;

import org.junit.Test;

public class WallpaperMoodTest {
    @Test public void timeOfDayUsesSunriseNoonAndDusk() {
        assertEquals(WallpaperMood.NIGHT, WallpaperMood.timeOfDay(7 * 60 + 19, 7 * 60 + 20, 18 * 60 + 20));
        assertEquals(WallpaperMood.MORNING, WallpaperMood.timeOfDay(7 * 60 + 20, 7 * 60 + 20, 18 * 60 + 20));
        assertEquals(WallpaperMood.MORNING, WallpaperMood.timeOfDay(11 * 60 + 59, 7 * 60 + 20, 18 * 60 + 20));
        assertEquals(WallpaperMood.EVENING, WallpaperMood.timeOfDay(12 * 60, 7 * 60 + 20, 18 * 60 + 20));
        assertEquals(WallpaperMood.EVENING, WallpaperMood.timeOfDay(18 * 60 + 49, 7 * 60 + 20, 18 * 60 + 20));
        assertEquals(WallpaperMood.NIGHT, WallpaperMood.timeOfDay(18 * 60 + 50, 7 * 60 + 20, 18 * 60 + 20));
    }

    @Test public void sunDefaultsWhenPlaceCannotBeUsed() {
        int[] defaults = {WallpaperMood.DEFAULT_SUNRISE, WallpaperMood.DEFAULT_SUNSET};
        assertArrayEquals(defaults, WallpaperMood.sun(LocalDate.of(2026, 10, 22), "", "", ZoneId.of("UTC")));
        assertArrayEquals(defaults, WallpaperMood.sun(LocalDate.of(2026, 10, 22), "north", "0", ZoneId.of("UTC")));
    }

    @Test public void selectionRetainsOrderAndFallsBackWhenAGroupIsUnavailable() {
        List<File> all = files("a.jpg", "b.jpg", "c.jpg");
        Map<String, Set<String>> groups = new HashMap<>();
        groups.put(WallpaperMood.NIGHT, new HashSet<>(Arrays.asList("c.jpg", "a.jpg")));
        groups.put(WallpaperMood.MORNING, Collections.singleton("gone.jpg"));
        assertEquals(Arrays.asList("a.jpg", "c.jpg"), names(WallpaperMood.select(all, groups, WallpaperMood.NIGHT)));
        assertEquals(all, WallpaperMood.select(all, groups, WallpaperMood.MORNING));
        assertEquals(all, WallpaperMood.select(all, groups, WallpaperMood.EVENING));
    }

    private static List<File> files(String... names) {
        List<File> files = new ArrayList<>();
        for (String name : names) files.add(new File("/walls", name));
        return files;
    }

    private static List<String> names(List<File> files) {
        List<String> names = new ArrayList<>();
        for (File file : files) names.add(file.getName());
        return names;
    }
}
