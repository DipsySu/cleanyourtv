package com.gathin.tvhome;

import android.content.Context;
import android.content.SharedPreferences;
import android.content.res.Resources;
import android.graphics.Color;
import android.os.Environment;
import android.util.Log;

import org.json.JSONArray;
import org.json.JSONObject;

import java.io.File;
import java.io.FileInputStream;
import java.io.FileOutputStream;
import java.io.IOException;
import java.io.InputStream;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.Collections;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;

/**
 * The launcher's settings: the values in res/values/config.xml, with an optional overlay read from
 * {@code config.json} in the app's external files directory
 * ({@code /sdcard/Android/data/com.gathin.tvhome/files/}). Every key in the JSON is optional and an
 * unknown or badly typed key is ignored, so a theme can change the dock and the look without a rebuild:
 * {@code tools/theme.sh themes/<name>} pushes a theme folder there and restarts Home.
 *
 * Read once in {@link MainActivity#onCreate}; nothing here touches the network.
 */
final class Config {
    private static final String TAG = "TvHome.Config";
    static final String FILE_NAME = "config.json";
    static final String WALLPAPER_NAME = "wallpaper.jpg";
    static final String SETTINGS_NAME = "launcher_settings";
    static final String SETTINGS_REVISION_KEY = "settings_revision";
    static final String ROWS_BELOW_DOCK_KEY = "rows_below_dock";
    static final String WALLPAPER_CHOICE_KEY = "wallpaper_choice";
    private static final String THEME_REVISION_NAME = "theme_revision";
    private static final String THEME_SIGNATURE_KEY = "theme_signature";

    final List<String> dockApps;
    /** Grid apps fill the dock slots dock_apps leaves free (config.xml, fill_dock); on by default, false leaves the slots empty. */
    final boolean fillDock;
    final List<String> hiddenApps;
    final String liveTvPackage;
    final String liveTvAction;
    /** Package to the action its tile sends instead of opening the start screen (config.xml, launch_actions). */
    final Map<String, String> launchActions;
    /** Package to the name its tile shows instead of the app's label (config.xml, app_labels). */
    final Map<String, String> appLabels;
    /**
     * Package to the banner its tile shows instead of the app's art (config.xml, app_banners): a theme pack's
     * banners/ image, or a banner_* drawable the APK has. The APK's own list is empty; the themes bring the art.
     */
    final Map<String, String> appBanners;
    final String sourcePanelService;
    final String sourcePanelAction;
    final String inputAction;
    final int columns;
    /** Independent dock slots; 0 in legacy overlays means follow {@link #columns}. */
    final int dockColumns;
    final boolean animations;
    final boolean advancedEffects;
    final int rowsBelowDock;
    final boolean shamsiDate;
    /** Name after the greeting ("Good morning, Mr. Trịnh"); empty for the greeting alone. */
    final String greetingName;
    final boolean moduleCards;
    /** Calmer motion for weak GPUs (config.xml, reduced_motion): stiff spring, short fades, no replay. */
    final boolean reducedMotion;
    /** The focused dock app's name in large type above the dock (config.xml, dock_title). */
    final boolean dockTitle;
    /** The dock as its own row: band, no names, parked low (config.xml dock_row). false: one plain grid. */
    final boolean dockRow;
    /** Names under every tile, dimmed until focused (config.xml always_show_names); the dock band grows for them. */
    final boolean alwaysShowNames;
    /** Reorder button in the top bar (config.xml reorder_button); the Settings long-press menu offers it either way. */
    final boolean reorderButton;
    /** Show the Wi-Fi/Ethernet pill in the top bar (config.xml, show_network_pill). */
    final boolean showNetworkPill;
    /** Wi-Fi and Settings pills as round icon buttons, Inputs keeps its label (config.xml icon_only_buttons). */
    final boolean iconOnlyButtons;
    /** App library as a round button in the top bar (config.xml library_button); needs app_library. */
    final boolean libraryButton;
    /** With icon_only_buttons, the Wi-Fi pill keeps the network name up to this width in dp (0: icon only). */
    final int wifiLabelWidth;
    /** Decode wallpapers in 32-bit colour instead of RGB_565 (config.xml wallpaper_true_color). */
    final boolean wallpaperTrueColor;
    final String vpnApp;
    final boolean showHomeSettingsShortcut;
    /** One line under the clock: CPU, free memory, free storage. Off unless config or a theme turns it on. */
    final boolean showStats;
    /** App library pill after the last Home row (config.xml app_library). */
    final boolean appLibrary;
    /** Background colour behind everything, #RRGGBB; black unless a theme says otherwise. */
    final int backgroundColor;
    /** Time-of-day backdrop, 0 to 100 (config.xml, sky_intensity); 0 keeps the plain background. */
    final int skyIntensity;
    /** Remote keycodes that open Settings through HomeKeyService (config.xml, settings_key_keycodes). */
    final int[] settingsKeycodes;
    /** Extra keycodes that open the input switcher in InputKeyService (config.xml input_key_keycodes). */
    final int[] inputKeycodes;
    /** Remote buttons that open an app, "keycode:package" or "KEYCODE_NAME:package" (config.xml app_keys). */
    final List<String> appKeys;
    /** The Settings button opens the quick settings panel instead of the TV's Settings (settings_key_panel). */
    final boolean settingsKeyPanel;
    /** Whether themes may show a wallpaper (config.json, wallpaper). */
    final boolean wallpaperEnabled;
    /** Full-screen picture behind the launcher, or null for the plain colour. */
    final File wallpaper;
    /** Rotating theme images, or the single wallpaper when no collection is configured. */
    final List<File> wallpapers;
    final int wallpaperRotationMinutes;
    final int wallpaperDim;
    /**
     * Playback order for a wallpaper collection: {@code sequential} or {@code shuffle}. Missing or
     * invalid values keep the historical shuffle so existing themes rotate exactly as before.
     */
    final String wallpaperOrder;
    /** Optional local-time groups for a rotating wallpaper collection. Empty retains the historical rotation. */
    final Map<String, Set<String>> wallpaperMoods;
    /** Whether the overlay file was present and parsed. */
    final boolean overlayApplied;
    /** Festive skin from a theme (festival, festival_until, greeting, accent_color); {@link Festival#NONE} if none. */
    final Festival festival;
    /** F1 weekends from a theme's race_calendar (see RaceWeekend); empty when the theme has none. */
    final List<RaceWeekend.Race> raceCalendar;
    /** Cinematic top shelf (config.xml, cinematic_home): the focused dock app's artwork behind a larger shelf. */
    final boolean cinematicHome;
    /** The glow in the focused app's colour behind the dock (config.xml, ambient_glow); false keeps the background plain. */
    final boolean ambientGlow;
    /** Minutes Home may sit untouched before the clock screensaver (config.xml, home_idle_clock_minutes); 0 is off. */
    final int homeIdleClockMinutes;
    /**
     * The header's look (config.xml header_style): {@link HeaderStyle#DEFAULT}, the one the APK starts with, or a
     * theme's {@link HeaderStyle#ODYSSEY}, {@link HeaderStyle#ANIMAL_CROSSING} or {@link HeaderStyle#ZELDA}.
     */
    final String headerStyle;
    /** Wallpaper filename to the kingdom the Odyssey header names before the greeting (config.xml wallpaper_names). */
    final Map<String, String> wallpaperNames;
    /**
     * Wallpaper filename to the icon before the Odyssey clock, "icons/coin-cap.webp" in the theme pack (config.xml
     * wallpaper_coins); HeaderStyle.coin reads it, and a picture without one shows the gold vector coin.
     */
    final Map<String, String> wallpaperCoins;
    /** Wallpaper filename to the "#RRGGBB" the dock tray is tinted with (config.xml wallpaper_tints); see DockTint. */
    final Map<String, String> wallpaperTints;
    /** Equal padding around dock tiles, opt-in so existing themes retain their spacing. */
    final boolean dockEvenPadding;
    /** Draw a frosted wallpaper sample behind the dock and translucent theme banners. */
    final boolean dockGlass;
    /** Resolved asset root; imported themes live outside the APK in the private theme library. */
    final File themeDirectory;
    /**
     * The Home clock's typeface, "fonts/fredoka.ttf" in {@link #themeDirectory} (config clock_font), whatever the
     * header style; "" (none, or not a fonts/ path ThemeFont accepts) leaves the header's own typeface.
     */
    final String clockFont;
    /**
     * {@link #clockFont}'s variation, "'wght' 700, 'wdth' 120" (config clock_font_axes, see ThemeFont.axes); "" for
     * the font's default instance, also when the axes are wrong.
     */
    final String clockFontAxes;
    final String themeIdentity;
    final long themeRevision;

    private Config(List<String> dockApps, boolean fillDock, List<String> hiddenApps, String liveTvPackage,
                   String liveTvAction, Map<String, String> launchActions, Map<String, String> appLabels,
                   Map<String, String> appBanners, String sourcePanelService, String sourcePanelAction, String inputAction,
                   int columns, int dockColumns, int rowsBelowDock, boolean animations, boolean advancedEffects,
                   boolean shamsiDate, String greetingName, boolean moduleCards, boolean reducedMotion, boolean dockTitle, boolean dockRow, boolean reorderButton, boolean showNetworkPill, boolean iconOnlyButtons, boolean libraryButton, int wifiLabelWidth, boolean alwaysShowNames, boolean wallpaperTrueColor, String vpnApp,
                   boolean showHomeSettingsShortcut, boolean showStats, boolean appLibrary, int backgroundColor, int skyIntensity,
                   int[] settingsKeycodes, boolean settingsKeyPanel, boolean wallpaperEnabled, File wallpaper, List<File> wallpapers,
                   int wallpaperRotationMinutes, int wallpaperDim, String wallpaperOrder, Map<String, Set<String>> wallpaperMoods, boolean overlayApplied,
                   Festival festival, int[] inputKeycodes, List<String> appKeys,
                   List<RaceWeekend.Race> raceCalendar, boolean cinematicHome, boolean ambientGlow, int homeIdleClockMinutes,
                   String headerStyle, Map<String, String> wallpaperNames, Map<String, String> wallpaperCoins,
                   Map<String, String> wallpaperTints, boolean dockEvenPadding, boolean dockGlass, File themeDirectory,
                   String themeIdentity, long themeRevision, String clockFont, String clockFontAxes) {
        this.inputKeycodes = inputKeycodes;
        this.appKeys = Collections.unmodifiableList(appKeys);
        this.dockApps = Collections.unmodifiableList(dockApps);
        this.fillDock = fillDock;
        this.hiddenApps = Collections.unmodifiableList(hiddenApps);
        this.liveTvPackage = liveTvPackage;
        this.liveTvAction = liveTvAction;
        this.launchActions = Collections.unmodifiableMap(launchActions);
        this.appLabels = Collections.unmodifiableMap(appLabels);
        this.appBanners = Collections.unmodifiableMap(appBanners);
        this.sourcePanelService = sourcePanelService;
        this.sourcePanelAction = sourcePanelAction;
        this.inputAction = inputAction;
        this.columns = columns;
        this.dockColumns = dockColumns;
        this.rowsBelowDock = rowsBelowDock;
        this.animations = animations;
        this.advancedEffects = advancedEffects;
        this.shamsiDate = shamsiDate;
        this.greetingName = greetingName;
        this.moduleCards = moduleCards;
        this.reducedMotion = reducedMotion;
        this.dockTitle = dockTitle;
        this.dockRow = dockRow;
        this.reorderButton = reorderButton;
        this.showNetworkPill = showNetworkPill;
        this.iconOnlyButtons = iconOnlyButtons;
        this.libraryButton = libraryButton;
        this.wifiLabelWidth = wifiLabelWidth;
        this.alwaysShowNames = alwaysShowNames;
        this.wallpaperTrueColor = wallpaperTrueColor;
        this.vpnApp = vpnApp;
        this.showHomeSettingsShortcut = showHomeSettingsShortcut;
        this.showStats = showStats;
        this.appLibrary = appLibrary;
        this.backgroundColor = backgroundColor;
        this.skyIntensity = skyIntensity;
        this.settingsKeycodes = settingsKeycodes;
        this.settingsKeyPanel = settingsKeyPanel;
        this.wallpaperEnabled = wallpaperEnabled;
        this.wallpaper = wallpaper;
        this.wallpapers = Collections.unmodifiableList(wallpapers);
        this.wallpaperRotationMinutes = wallpaperRotationMinutes;
        this.wallpaperDim = wallpaperDim;
        this.wallpaperOrder = wallpaperOrder;
        this.wallpaperMoods = Collections.unmodifiableMap(wallpaperMoods);
        this.overlayApplied = overlayApplied;
        this.festival = festival;
        this.raceCalendar = Collections.unmodifiableList(raceCalendar);
        this.cinematicHome = cinematicHome;
        this.ambientGlow = ambientGlow;
        this.homeIdleClockMinutes = homeIdleClockMinutes;
        this.headerStyle = headerStyle;
        this.wallpaperNames = Collections.unmodifiableMap(wallpaperNames);
        this.wallpaperCoins = Collections.unmodifiableMap(wallpaperCoins);
        this.wallpaperTints = Collections.unmodifiableMap(wallpaperTints);
        this.dockEvenPadding = dockEvenPadding;
        this.dockGlass = dockGlass;
        this.themeDirectory = themeDirectory;
        this.themeIdentity = themeIdentity;
        this.themeRevision = themeRevision;
        this.clockFont = clockFont;
        this.clockFontAxes = clockFontAxes;
    }

    /** The folder the theme tools push into; null when external storage is unavailable. */
    static File dir(Context ctx) {
        return ctx.getExternalFilesDir(null);
    }

    static Config load(Context ctx) {
        return resolve(ctx, ThemeStore.snapshot(ctx), true, true);
    }

    /**
     * Resolves a package for the settings preview without activating it or updating stored choices. The currently
     * active entry may show the user's fixed or disabled wallpaper. A different entry keeps global layout choices
     * but shows its own theme wallpaper, which makes the preview useful before activation.
     */
    static Config preview(Context ctx, ThemeStore.Entry entry) throws IOException {
        ThemeStore.Snapshot snapshot = ThemeStore.preview(ctx, entry);
        // An older installed version of the active id is still a different preview: it must not inherit
        // the active version's fixed/disabled wallpaper choice.
        boolean active = entry != null && entry.id.equals(ThemeStore.activeId(ctx))
                && entry.directory != null && entry.directory.equals(ThemeStore.activeDir(ctx));
        return resolve(ctx, snapshot, active, false);
    }

    private static Config resolve(Context ctx, ThemeStore.Snapshot theme, boolean honorWallpaperChoice,
                                  boolean persistLegacyOverlay) {
        Resources res = ctx.getResources();
        List<String> dock = new ArrayList<>(Arrays.asList(res.getStringArray(R.array.dock_apps)));
        boolean fillDock = res.getBoolean(R.bool.fill_dock);
        List<String> hidden = new ArrayList<>(Arrays.asList(res.getStringArray(R.array.hidden_apps)));
        String liveTv = res.getString(R.string.live_tv_package).trim();
        String liveTvAction = res.getString(R.string.live_tv_action).trim();
        List<String> launchActions = new ArrayList<>(Arrays.asList(res.getStringArray(R.array.launch_actions)));
        List<String> appLabels = new ArrayList<>(Arrays.asList(res.getStringArray(R.array.app_labels)));
        List<String> appBanners = new ArrayList<>(Arrays.asList(res.getStringArray(R.array.app_banners)));
        String panelService = res.getString(R.string.source_panel_service).trim();
        String panelAction = res.getString(R.string.source_panel_action).trim();
        String inputAction = res.getString(R.string.input_action).trim();
        int columns = res.getInteger(R.integer.columns);
        int dockColumns = res.getInteger(R.integer.dock_columns);
        int rowsBelow = res.getInteger(R.integer.rows_below_dock);
        boolean animations = res.getBoolean(R.bool.animations);
        boolean advancedEffects = res.getBoolean(R.bool.advanced_effects);
        boolean shamsi = res.getBoolean(R.bool.shamsi_date);
        String greetingName = res.getString(R.string.greeting_name).trim();
        boolean moduleCards = res.getBoolean(R.bool.module_cards);
        boolean reducedMotion = res.getBoolean(R.bool.reduced_motion);
        boolean dockTitle = res.getBoolean(R.bool.dock_title);
        boolean dockRow = res.getBoolean(R.bool.dock_row);
        boolean reorderButton = res.getBoolean(R.bool.reorder_button);
        boolean showNetworkPill = res.getBoolean(R.bool.show_network_pill);
        boolean iconOnlyButtons = res.getBoolean(R.bool.icon_only_buttons);
        boolean libraryButton = res.getBoolean(R.bool.library_button);
        int wifiLabelWidth = res.getInteger(R.integer.wifi_label_width);
        boolean alwaysShowNames = res.getBoolean(R.bool.always_show_names);
        boolean wallpaperTrueColor = res.getBoolean(R.bool.wallpaper_true_color);
        String vpn = res.getString(R.string.vpn_app).trim();
        boolean homeSettings = res.getBoolean(R.bool.show_home_settings_shortcut);
        boolean showStats = res.getBoolean(R.bool.show_stats);
        boolean library = res.getBoolean(R.bool.app_library);
        int background = 0xFF000000;
        int skyIntensity = res.getInteger(R.integer.sky_intensity);
        int[] settingsKeycodes = res.getIntArray(R.array.settings_key_keycodes);
        boolean settingsKeyPanel = res.getBoolean(R.bool.settings_key_panel);
        int[] inputKeycodes = res.getIntArray(R.array.input_key_keycodes);
        List<String> appKeys = new ArrayList<>(Arrays.asList(res.getStringArray(R.array.app_keys)));
        boolean cinematic = res.getBoolean(R.bool.cinematic_home);
        boolean dockEvenPadding = res.getBoolean(R.bool.dock_even_padding);
        boolean ambientGlow = res.getBoolean(R.bool.ambient_glow);
        int idleClockMinutes = res.getInteger(R.integer.home_idle_clock_minutes);
        String headerStyle = res.getString(R.string.header_style).trim();
        List<String> wallpaperNames = new ArrayList<>(Arrays.asList(res.getStringArray(R.array.wallpaper_names)));
        List<String> wallpaperCoins = new ArrayList<>(Arrays.asList(res.getStringArray(R.array.wallpaper_coins)));
        List<String> wallpaperTints = new ArrayList<>(Arrays.asList(res.getStringArray(R.array.wallpaper_tints)));
        JSONObject wallpaperMoodsJson = null;
        // The APK has no font of its own for the clock: only a theme names one, so the default is none.
        String clockFont = "";
        List<String> clockFontAxes = new ArrayList<>();
        boolean applied = false;

        File legacyDir = dir(ctx);
        File legacyFile = legacyDir != null ? new File(legacyDir, FILE_NAME) : null;
        boolean mounted = Environment.MEDIA_MOUNTED.equals(Environment.getExternalStorageState());
        JSONObject json = persistLegacyOverlay ? readOverlay(ctx, legacyFile, mounted)
                : read(mounted ? legacyFile : new File(ctx.getFilesDir(), FILE_NAME));
        JSONObject packageOverlay = theme.overlay;
        File dir = theme.directory;
        File file = dir != null ? new File(dir, FILE_NAME) : null;
        String themeIdentity = theme.identity;
        // Device-specific launch actions, hidden apps and saved dock behavior remain in the legacy layer.
        // ThemeStore validates that a portable pack can only override presentation fields.
        if (packageOverlay != null) json = mergePresentation(json, packageOverlay);
        if (json != null) {
            applied = true;
            dock = stringList(json, "dock_apps", dock);
            fillDock = bool(json, "fill_dock", fillDock);
            hidden = stringList(json, "hidden_apps", hidden);
            liveTv = string(json, "live_tv_package", liveTv);
            liveTvAction = string(json, "live_tv_action", liveTvAction);
            launchActions = stringList(json, "launch_actions", launchActions);
            appLabels = stringList(json, "app_labels", appLabels);
            appBanners = stringList(json, "app_banners", appBanners);
            panelService = string(json, "source_panel_service", panelService);
            panelAction = string(json, "source_panel_action", panelAction);
            inputAction = string(json, "input_action", inputAction);
            columns = integer(json, "columns", columns, 1, 8);
            dockColumns = integer(json, "dock_columns", dockColumns, 0, 8);
            rowsBelow = integer(json, "rows_below_dock", rowsBelow, 0, 3);
            animations = bool(json, "animations", animations);
            advancedEffects = bool(json, "advanced_effects", advancedEffects);
            shamsi = bool(json, "shamsi_date", shamsi);
            greetingName = string(json, "greeting_name", greetingName).trim();
            moduleCards = bool(json, "module_cards", moduleCards);
            reducedMotion = bool(json, "reduced_motion", reducedMotion);
            dockTitle = bool(json, "dock_title", dockTitle);
            dockRow = bool(json, "dock_row", dockRow);
            reorderButton = bool(json, "reorder_button", reorderButton);
            showNetworkPill = bool(json, "show_network_pill", showNetworkPill);
            iconOnlyButtons = bool(json, "icon_only_buttons", iconOnlyButtons);
            libraryButton = bool(json, "library_button", libraryButton);
            wifiLabelWidth = integer(json, "wifi_label_width", wifiLabelWidth, 0, 300);
            alwaysShowNames = bool(json, "always_show_names", alwaysShowNames);
            wallpaperTrueColor = bool(json, "wallpaper_true_color", wallpaperTrueColor);
            vpn = string(json, "vpn_app", vpn);
            homeSettings = bool(json, "show_home_settings_shortcut", homeSettings);
            showStats = bool(json, "show_stats", showStats);
            library = bool(json, "app_library", library);
            background = color(json, "background_color", background);
            skyIntensity = integer(json, "sky_intensity", skyIntensity, 0, 100);
            settingsKeycodes = intArray(json, "settings_key_keycodes", settingsKeycodes);
            settingsKeyPanel = bool(json, "settings_key_panel", settingsKeyPanel);
            inputKeycodes = intArray(json, "input_key_keycodes", inputKeycodes);
            appKeys = stringList(json, "app_keys", appKeys);
            cinematic = bool(json, "cinematic_home", cinematic);
            dockEvenPadding = bool(json, "dock_even_padding", dockEvenPadding);
            ambientGlow = bool(json, "ambient_glow", ambientGlow);
            idleClockMinutes = integer(json, "home_idle_clock_minutes", idleClockMinutes, 0, 1440);
            headerStyle = string(json, "header_style", headerStyle);
            wallpaperNames = stringList(json, "wallpaper_names", wallpaperNames);
            wallpaperCoins = stringList(json, "wallpaper_coins", wallpaperCoins);
            wallpaperTints = stringList(json, "wallpaper_tints", wallpaperTints);
            wallpaperMoodsJson = json.optJSONObject("wallpaper_moods");
            // A clock font lives in a pack's fonts/ folder, so only the active pack names one: the legacy layer sits
            // on external storage, where theme.sh puts no fonts, and must not leak its keys into a pack without them.
            if (packageOverlay != null && packageOverlay.has("clock_font"))
                clockFont = string(json, "clock_font", clockFont);
            if (packageOverlay != null && packageOverlay.has("clock_font_axes"))
                clockFontAxes = stringList(json, "clock_font_axes", clockFontAxes);
        }
        // Theme signatures only invalidate the wallpaper pick: layout and motion choices belong
        // to the launcher until the user explicitly chooses Follow theme.
        SharedPreferences choices = ctx.getSharedPreferences(SETTINGS_NAME, Context.MODE_PRIVATE);
        // Unmounted storage looks like a theme reset; compare only once the file is readable.
        if (persistLegacyOverlay && (mounted || packageOverlay != null)) syncThemeChoices(choices, dir, file, themeIdentity);
        int chosenColumns = choices.getInt("columns", columns);
        if (chosenColumns >= 4 && chosenColumns <= 7) columns = chosenColumns;
        int chosenRows = choices.getInt(ROWS_BELOW_DOCK_KEY, rowsBelow);
        if (chosenRows >= 0 && chosenRows <= 3) rowsBelow = chosenRows;
        animations = choices.getBoolean("animations", animations);
        advancedEffects = choices.getBoolean("advanced_effects", advancedEffects);
        File wallpaper = dir != null ? new File(dir, WALLPAPER_NAME) : null;
        if (wallpaper != null && !(wallpaper.isFile() && wallpaper.length() > 0)) wallpaper = null;
        // A theme can also switch the wallpaper off while the file is still there.
        boolean wallpaperEnabled = json == null || bool(json, "wallpaper", true);
        if (!wallpaperEnabled) wallpaper = null;
        int rotationMinutes = json == null ? 0 : integer(json, "wallpaper_rotation_minutes", 0, 0, 1440);
        int wallpaperDim = json == null ? 0 : integer(json, "wallpaper_dim", 0, 0, 90);
        String wallpaperOrder = json == null ? WallpaperRotation.ORDER_SHUFFLE
                : string(json, "wallpaper_order", WallpaperRotation.ORDER_SHUFFLE);
        // An unknown order must not silently change how an existing collection rotates.
        if (!WallpaperRotation.validOrder(wallpaperOrder)) wallpaperOrder = WallpaperRotation.ORDER_SHUFFLE;
        List<File> wallpapers = new ArrayList<>();
        if ((rotationMinutes > 0 || wallpaperMoodsJson != null) && dir != null && wallpaperEnabled) {
            wallpapers.addAll(WallpaperRotation.images(new File(dir, "wallpapers")));
        }
        if (wallpapers.isEmpty() && wallpaper != null) wallpapers.add(wallpaper);
        Map<String, Set<String>> wallpaperMoods = WallpaperMood.parse(wallpaperMoodsJson, wallpapers);
        // An on-TV wallpaper pick overrides the theme: a filename from the wallpapers/
        // collection, or "none". Unset means the theme decides (off by default).
        String wallpaperChoice = honorWallpaperChoice ? choices.getString(WALLPAPER_CHOICE_KEY, null) : null;
        if ("none".equals(wallpaperChoice)) {
            wallpapers.clear();
            wallpaper = null;
            wallpaperEnabled = false;
            wallpaperMoods = Collections.emptyMap();
        } else if (wallpaperChoice != null && dir != null) {
            File picked = WallpaperRotation.find(
                    WallpaperRotation.images(new File(dir, "wallpapers")), wallpaperChoice);
            if (picked == null && wallpaperChoice.equals(
                    wallpaper != null ? wallpaper.getName() : "")) picked = wallpaper;
            if (picked != null) {
                wallpapers.clear();
                wallpapers.add(picked);
                wallpaper = picked;
                wallpaperEnabled = true;
                wallpaperMoods = Collections.emptyMap();
            }
        }
        // A festive skin comes only from a theme; config.xml has no festival.
        Festival festival = json == null ? Festival.NONE : Festival.parse(string(json, "festival", ""),
                string(json, "festival_until", ""), string(json, "greeting", ""), string(json, "accent_color", ""));

        return new Config(dock, fillDock, hidden, liveTv, liveTvAction, packageMap(launchActions), packageMap(appLabels),
                packageMap(appBanners), panelService,
                panelAction, inputAction,
                Math.max(1, columns), dockColumns == 0 ? Math.max(1, columns) : dockColumns,
                Math.max(0, rowsBelow), animations, advancedEffects,
                shamsi, greetingName, moduleCards, reducedMotion, dockTitle, dockRow, reorderButton, showNetworkPill, iconOnlyButtons, libraryButton, wifiLabelWidth, alwaysShowNames, wallpaperTrueColor, vpn, homeSettings, showStats, library, background,
                Math.max(0, Math.min(100, skyIntensity)), settingsKeycodes, settingsKeyPanel, wallpaperEnabled, wallpaper,
                wallpapers, rotationMinutes, wallpaperDim, wallpaperOrder, wallpaperMoods, applied,
                festival, inputKeycodes, appKeys, json == null ? Collections.emptyList() : raceCalendar(json), cinematic, ambientGlow,
                Math.max(0, idleClockMinutes),
                // An unknown style is the default one, whichever layer named it.
                HeaderStyle.parse(headerStyle), packageMap(wallpaperNames),
                // Checked where they are looked up (HeaderStyle.coin, DockTint.of): a bad entry is no coin or tint.
                packageMap(wallpaperCoins), packageMap(wallpaperTints), dockEvenPadding,
                json != null && bool(json, "dock_glass", false), dir, themeIdentity, theme.revision,
                // Checked again where the file is opened (ThemeTypeface.load): a bad path or file is no font.
                ThemeFont.path(clockFont), axesOrDefault(clockFontAxes));
    }

    /**
     * {@code "race_calendar": [{"round": 18, "name": "United States Grand Prix", "place": "Austin",
     * "sessions": [{"name": "FP1", "start": "2026-10-23T17:30:00Z"}, ...]}, ...]}. A race or session that does
     * not parse is left out on its own; the rest of the calendar still counts.
     */
    private static List<RaceWeekend.Race> raceCalendar(JSONObject json) {
        List<RaceWeekend.Race> races = new ArrayList<>();
        JSONArray list = json.optJSONArray("race_calendar");
        if (list == null) return races;
        for (int i = 0; i < list.length(); i++) {
            JSONObject r = list.optJSONObject(i);
            JSONArray sessions = r == null ? null : r.optJSONArray("sessions");
            if (sessions == null) continue;
            List<RaceWeekend.Session> parsed = new ArrayList<>();
            for (int j = 0; j < sessions.length(); j++) {
                JSONObject s = sessions.optJSONObject(j);
                if (s == null) continue;
                String name = s.optString("name", "").trim();
                try {
                    if (!name.isEmpty()) parsed.add(new RaceWeekend.Session(name, java.time.Instant.parse(s.optString("start", ""))));
                } catch (java.time.format.DateTimeParseException ignored) {
                    // a session without a readable start time cannot be counted down
                }
            }
            if (!parsed.isEmpty()) races.add(new RaceWeekend.Race(r.optInt("round", 0),
                    r.optString("name", "Grand Prix").trim(), r.optString("place", "").trim(), parsed));
        }
        return races;
    }

    private static void syncThemeChoices(SharedPreferences choices, File dir, File config, String identity) {
        File revision = dir == null ? null : new File(dir, THEME_REVISION_NAME);
        String token = revisionToken(revision);
        String signature = ("legacy@0".equals(identity) ? "" : identity + ":")
                + fileStamp(config) + ":" + token;
        ThemePreferenceSync.sync(new ThemePreferenceSync.Store() {
            @Override public String getThemeSignature() { return choices.getString(THEME_SIGNATURE_KEY, null); }

            @Override public void writeThemeSignature(String value, boolean clearWallpaperChoice) {
                SharedPreferences.Editor editor = choices.edit();
                if (clearWallpaperChoice) editor.remove(WALLPAPER_CHOICE_KEY);
                editor.putString(THEME_SIGNATURE_KEY, value).commit();
            }
        }, signature, !"absent".equals(token));
    }

    private static String fileStamp(File file) {
        return file != null && file.isFile() ? file.length() + "@" + file.lastModified() : "absent";
    }

    private static JSONObject mergePresentation(JSONObject base, JSONObject overlay) {
        JSONObject merged = new JSONObject();
        try {
            if (base != null) for (java.util.Iterator<String> it = base.keys(); it.hasNext();) {
                String key = it.next();
                merged.put(key, base.get(key));
            }
            for (java.util.Iterator<String> it = overlay.keys(); it.hasNext();) {
                String key = it.next();
                Object value = overlay.get(key);
                // Package maps are convenient JSON objects; legacy themes use package=value arrays.
                if (value instanceof JSONObject && ("app_banners".equals(key)
                        || "wallpaper_names".equals(key) || "wallpaper_coins".equals(key)
                        || "wallpaper_tints".equals(key) || "clock_font_axes".equals(key))) {
                    JSONObject map = (JSONObject) value;
                    JSONArray entries = new JSONArray();
                    for (java.util.Iterator<String> names = map.keys(); names.hasNext();) {
                        String name = names.next();
                        entries.put(name + "=" + map.getString(name));
                    }
                    value = entries;
                }
                merged.put(key, value);
            }
        } catch (org.json.JSONException invalid) {
            Log.w(TAG, "could not merge theme presentation", invalid);
            return base;
        }
        return merged;
    }

    /** The variation string for clock_font_axes, or "" (the default instance) when they are missing or wrong. */
    private static String axesOrDefault(List<String> entries) {
        String axes = ThemeFont.axes(entries);
        return axes == null ? "" : axes;
    }

    private static String revisionToken(File file) {
        if (file == null || !file.isFile() || file.length() > 64) return "absent";
        try (InputStream in = new FileInputStream(file)) {
            byte[] bytes = new byte[(int) file.length()];
            int n = in.read(bytes);
            return n > 0 ? new String(bytes, 0, n, StandardCharsets.US_ASCII) : "absent";
        } catch (Exception ignored) {
            return "absent";
        }
    }

    /** Reads and parses the overlay; any problem means "no overlay", never a crash on the home screen. */
    /**
     * The overlay, or before external storage is mounted, the copy kept from the last time it was read. Home can
     * start before the card is mounted (seen at every boot on a Xiaomi MiTV-MTEQ0), and without the copy it comes
     * up with the built-in dock order. A missing file on mounted storage still means no overlay.
     */
    private static JSONObject readOverlay(Context ctx, File file, boolean mounted) {
        File copy = new File(ctx.getFilesDir(), FILE_NAME);
        if (!mounted) return read(copy);
        JSONObject json = read(file);
        if (json == null) {
            copy.delete();
        } else {
            try (FileOutputStream out = new FileOutputStream(copy)) {
                out.write(json.toString().getBytes(StandardCharsets.UTF_8));
            } catch (IOException e) {
                Log.w(TAG, "could not keep a copy of " + file + ": " + e.getMessage());
            }
        }
        return json;
    }

    private static JSONObject read(File file) {
        if (file == null || !file.isFile()) return null;
        if (file.length() > 64 * 1024) {
            Log.w(TAG, "ignoring " + file + ": larger than 64 KB");
            return null;
        }
        try (InputStream in = new FileInputStream(file)) {
            byte[] buf = new byte[(int) file.length()];
            int n = 0, r;
            while (n < buf.length && (r = in.read(buf, n, buf.length - n)) > 0) n += r;
            String text = new String(buf, 0, n, StandardCharsets.UTF_8);
            if (text.startsWith("\uFEFF")) text = text.substring(1);   // Windows editors add a BOM
            return new JSONObject(text);
        } catch (Exception e) {
            Log.w(TAG, "ignoring " + file + ": " + e.getMessage());
            return null;
        }
    }

    private static String string(JSONObject o, String key, String fallback) {
        Object v = o.opt(key);
        return v instanceof String ? ((String) v).trim() : fallback;
    }

    private static boolean bool(JSONObject o, String key, boolean fallback) {
        Object v = o.opt(key);
        return v instanceof Boolean ? (Boolean) v : fallback;
    }

    private static int integer(JSONObject o, String key, int fallback, int min, int max) {
        Object v = o.opt(key);
        if (!(v instanceof Number)) return fallback;
        int i = ((Number) v).intValue();
        return i < min || i > max ? fallback : i;
    }

    private static int color(JSONObject o, String key, int fallback) {
        Object v = o.opt(key);
        if (!(v instanceof String)) return fallback;
        try {
            int c = Color.parseColor(((String) v).trim());
            return c | 0xFF000000;   // always opaque: the window behind is black anyway
        } catch (IllegalArgumentException e) {
            return fallback;
        }
    }

    /** Positive keycodes only (vendor remotes use codes in the thousands); a list with anything else in it is ignored as a whole. */
    private static int[] intArray(JSONObject o, String key, int[] fallback) {
        Object v = o.opt(key);
        if (!(v instanceof JSONArray)) return fallback;
        JSONArray a = (JSONArray) v;
        int[] out = new int[a.length()];
        for (int i = 0; i < a.length(); i++) {
            Object item = a.opt(i);
            if (!(item instanceof Number)) return fallback;
            out[i] = ((Number) item).intValue();
            if (out[i] < 1) return fallback;
        }
        return out;
    }

    /** "package=value" entries; an entry without both halves is skipped, and a later entry for a package wins. */
    static Map<String, String> packageMap(List<String> entries) {
        Map<String, String> out = new HashMap<>();
        for (String entry : entries) {
            int eq = entry.indexOf('=');
            if (eq <= 0) continue;
            String pkg = entry.substring(0, eq).trim(), value = entry.substring(eq + 1).trim();
            if (!pkg.isEmpty() && !value.isEmpty()) out.put(pkg, value);
        }
        return out;
    }

    private static List<String> stringList(JSONObject o, String key, List<String> fallback) {
        Object v = o.opt(key);
        if (!(v instanceof JSONArray)) return fallback;
        JSONArray a = (JSONArray) v;
        List<String> out = new ArrayList<>();
        for (int i = 0; i < a.length(); i++) {
            Object item = a.opt(i);
            if (item instanceof String && !((String) item).trim().isEmpty()) out.add(((String) item).trim());
        }
        return out;
    }
}
