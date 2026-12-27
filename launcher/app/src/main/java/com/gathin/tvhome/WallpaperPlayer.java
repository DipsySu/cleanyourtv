package com.gathin.tvhome;

import android.animation.Animator;
import android.animation.AnimatorListenerAdapter;
import android.animation.ObjectAnimator;
import android.animation.ValueAnimator;
import android.content.Context;
import android.content.SharedPreferences;
import android.graphics.Bitmap;
import android.graphics.BitmapFactory;
import android.graphics.drawable.BitmapDrawable;
import android.graphics.drawable.Drawable;
import android.util.DisplayMetrics;
import android.util.Log;
import android.view.View;
import android.view.ViewGroup;
import android.widget.FrameLayout;
import android.widget.ImageView;

import java.io.File;
import java.time.LocalDate;
import java.time.LocalDateTime;
import java.time.ZoneId;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.Random;
import java.util.Set;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;

/**
 * Displays and rotates a theme's local wallpaper images while Home is visible. A rotated picture fades in over the one
 * before it (WallpaperFade) on a second view stacked right above, under the dim shade; when it is fully in, it moves
 * down to the first view and the second one empties again, so only one picture stays decoded between fades.
 */
final class WallpaperPlayer implements DockDecoration.FrostSource {
    /** Told on the main thread when a rotation puts another picture on screen. */
    interface OnChange {
        /**
         * {@code fadeMs}: the animator's unscaled duration, or 0 for a cut. Follow {@link OnProgress} for actual
         * timing, including the system animation duration scale.
         */
        void onWallpaperChanged(long fadeMs);
    }

    /** Receives the alpha actually applied to the incoming wallpaper, after interpolation. */
    interface OnProgress {
        /** {@code progress} is the visible incoming alpha, from 0 to 1. */
        void onWallpaperProgress(float progress);
    }

    private final FrameLayout root;
    /** The picture on screen; during a fade, the one the next picture fades in over. */
    private final ImageView image;
    /** The next picture fades in here, invisible between fades; null when no fade can happen (see the constructor). */
    private final ImageView incoming;
    /** WallpaperFade.duration: 0 with animations off or reduced_motion on, and the pictures are cut in. */
    private final long fadeMs;
    /** The incoming view's alpha, 0 to 1, made once and started again for each fade. */
    private ObjectAnimator fader;
    private final List<File> files;
    private final long interval;
    private final String order;
    private final Map<String, Set<String>> moods;
    private final String latitude, longitude;
    private LocalDate sunDay;
    private ZoneId sunZone;
    private int[] sun;
    private final SharedPreferences preferences;
    private final ExecutorService decoder = Executors.newSingleThreadExecutor();
    private final Random random = new Random();
    private final int width;
    /** config wallpaper_true_color: ARGB_8888 instead of RGB_565. */
    private final Bitmap.Config bitmapConfig;
    private final int height;
    /** The dock asks for these tiny bitmaps only when a glass theme is active. */
    private final boolean frostedDock;
    private Bitmap frostedCurrent;
    private Bitmap frostedIncoming;
    private float frostedProgress = 1f;
    private boolean active;
    private boolean closed;
    private boolean loading;
    private String displayed = "";
    /** Runs on the main thread when a rotation puts another picture on screen (the Odyssey header, the dock's tint). */
    private OnChange onChange;
    /** Runs on the main thread from the one wallpaper animator (or with 1 for a cut/settled wallpaper). */
    private OnProgress onProgress;

    WallpaperPlayer(Context context, FrameLayout root, Config config) {
        this.root = root;
        files = new ArrayList<>(config.wallpapers);
        interval = config.wallpaperRotationMinutes * 60_000L;
        bitmapConfig = config.wallpaperTrueColor ? Bitmap.Config.ARGB_8888 : Bitmap.Config.RGB_565;
        frostedDock = config.dockGlass && config.dockRow;
        order = config.wallpaperOrder;
        moods = config.wallpaperMoods;
        latitude = moods.isEmpty() ? "" : context.getString(R.string.latitude);
        longitude = moods.isEmpty() ? "" : context.getString(R.string.longitude);
        preferences = context.getSharedPreferences("wallpaper_rotation", Context.MODE_PRIVATE);
        // Playback state belongs to one collection. Changing the collection starts from its first
        // picture instead of resuming a filename that belonged to the previous one.
        String collection = config.themeIdentity + ":" + collectionKey(files);
        if (!collection.equals(preferences.getString("collection", ""))) {
            preferences.edit().putString("collection", collection)
                    .remove("image").remove("changed").apply();
        }
        DisplayMetrics metrics = context.getResources().getDisplayMetrics();
        width = metrics.widthPixels;
        height = metrics.heightPixels;
        fadeMs = WallpaperFade.duration(config.animations, config.reducedMotion);
        image = picture(context);
        boolean shown = config.wallpaperEnabled && !files.isEmpty();
        // Only a collection that rotates gets the second view. It is added now, while Home is laid out for the first
        // time, rather than at the first fade, and stays invisible (never drawn) between fades. An on-TV pick is a
        // collection of one, and recreates Home with its picture already shown, so it never fades.
        incoming = shown && fadeMs > 0 && interval > 0 && files.size() > 1 ? picture(context) : null;
        if (shown) {
            int index = 0;
            root.addView(image, index++, fill());
            if (incoming != null) {
                incoming.setVisibility(View.INVISIBLE);
                root.addView(incoming, index++, fill());
                fader = ObjectAnimator.ofFloat(incoming, View.ALPHA, 0f, 1f);
                fader.setInterpolator(WallpaperFade::eased);
                fader.setDuration(fadeMs);
                fader.addUpdateListener(animation -> dispatchProgress(animation.getAnimatedFraction()));
                fader.addListener(new AnimatorListenerAdapter() {
                    @Override
                    public void onAnimationEnd(Animator animation) {
                        // end() and cancel() both leave the next picture as the displayed one below. Consumers must
                        // land on that same state instead of being left at an arbitrary frame of a cancelled animator.
                        dispatchProgress(1f);
                        settle();   // its natural end, end() or cancel()
                    }
                });
            }
            // No shade layer at all when the theme doesn't dim: a full-screen view is overdraw on 1 GB TVs.
            if (config.wallpaperDim > 0) {
                View shade = new View(context);
                shade.setBackgroundColor((config.wallpaperDim * 255 / 100) << 24);
                shade.setImportantForAccessibility(View.IMPORTANT_FOR_ACCESSIBILITY_NO);
                root.addView(shade, index, fill());
            }
            showFirst();
        }
    }

    private static ImageView picture(Context context) {
        ImageView view = new ImageView(context);
        view.setScaleType(ImageView.ScaleType.CENTER_CROP);
        view.setImportantForAccessibility(View.IMPORTANT_FOR_ACCESSIBILITY_NO);
        return view;
    }

    private static FrameLayout.LayoutParams fill() {
        return new FrameLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.MATCH_PARENT);
    }

    /**
     * The picture Home opens with is decoded right here, on the main thread, as the single wallpaper always was:
     * Home's first frame already has it instead of drawing the plain colour and the picture popping in later.
     * Only the later changes of a rotation decode in the background. It is cut in, never faded.
     */
    private void showFirst() {
        String previous = preferences.getString("image", "");
        List<File> playable = playable();
        File first = WallpaperRotation.find(playable, previous);
        if (first == null) first = WallpaperRotation.pick(playable, previous, order, random);
        while (first != null) {
            Bitmap bitmap = decode(first);
            if (bitmap != null) {
                image.setImageBitmap(bitmap);
                frostedCurrent = frost(bitmap);
                displayed = first.getName();
                if (!displayed.equals(previous)) {
                    preferences.edit().putString("image", displayed)
                            .putLong("changed", System.currentTimeMillis()).apply();
                }
                return;
            }
            files.remove(first);   // unreadable or over 4K: try another, or keep the plain colour
            playable = playable();
            first = WallpaperRotation.pick(playable, previous, order, random);
        }
    }

    void start() {
        active = true;
        update();
    }

    /** Home is covered or going: a fade in progress lands at once, the new picture fully in. */
    void stop() {
        active = false;
        land();
    }

    void close() {
        active = false;
        closed = true;
        land();
        frostedCurrent = null;
        frostedIncoming = null;
        decoder.shutdownNow();
    }

    /** The filename of the picture on screen ("01-cap.jpg"), or "" when none is shown. */
    String displayed() {
        return displayed;
    }

    /** Tiny blurred copy of the settled wallpaper for the glass dock, or null when this theme does not use one. */
    @Override public Bitmap frostedCurrent() {
        return frostedCurrent;
    }

    /** Tiny blurred copy of the wallpaper fading in for the glass dock, or null while none is incoming. */
    @Override public Bitmap frostedIncoming() {
        return frostedIncoming;
    }

    /** The incoming frosted wallpaper's visible fraction, in the same clock as the full wallpaper fade. */
    @Override public float frostedProgress() {
        return frostedProgress;
    }

    /**
     * {@code listener} runs as each later change of picture starts, with how long its fade takes; the one Home opens
     * with is already {@link #displayed()}.
     */
    void setOnChange(OnChange listener) {
        onChange = listener;
    }

    /**
     * Observes the displayed wallpaper's real progress. Registering while the first wallpaper is already on screen
     * reports 1 immediately, so listeners have a settled initial state without guessing from a duration.
     */
    void setOnProgress(OnProgress listener) {
        onProgress = listener;
        if (listener != null) listener.onWallpaperProgress(1f);
    }

    void update() {
        if (!active || closed || loading || files.isEmpty()) return;
        String previous = preferences.getString("image", "");
        // If Home returns after a time boundary, a previous group image must not wait for its next interval.
        List<File> playable = playable();
        File selected = WallpaperRotation.find(playable, previous);
        long changed = preferences.getLong("changed", 0);
        // A change counts from this check, not from when its picture is decoded and shown a few hundred ms later: the
        // next minute tick comes a minute after this check, so a one-minute rotation is due on every tick rather than
        // falling those few hundred ms short and moving on every other one.
        long now = System.currentTimeMillis();
        if (selected == null || WallpaperRotation.due(changed, now, interval)) {
            selected = WallpaperRotation.pick(playable, previous, order, random);
        }
        if (selected == null || selected.getName().equals(displayed)) return;
        land();   // a fade still running lets go of the picture under it before another one is decoded
        File next = selected;
        loading = true;
        decoder.execute(() -> {
            Bitmap bitmap = decode(next);
            Bitmap frosted = frost(bitmap);
            // Starts the texture upload on the RenderThread now, so the fade's first frame doesn't wait for it.
            if (bitmap != null) bitmap.prepareToDraw();
            root.post(() -> {
                loading = false;
                if (closed || !active) {
                    if (bitmap != null) bitmap.recycle();
                    return;
                }
                if (bitmap == null) {
                    files.remove(next);
                    Log.w("TvHome.Wallpaper", "Skipping unreadable image: " + next.getName());
                    update();
                    return;
                }
                displayed = next.getName();
                if (!displayed.equals(previous) || changed == 0) {
                    preferences.edit().putString("image", displayed).putLong("changed", now).apply();
                }
                // The recipient resolves names (for the tray, header and coin) before progress can expose the new
                // picture. In particular, ObjectAnimator may issue its first frame synchronously from start().
                long fade = canFade() ? fadeMs : 0;
                if (onChange != null) onChange.onWallpaperChanged(fade);
                show(bitmap, frosted, fade > 0);
            });
        });
    }

    /** The time group's pictures, or the full collection for older themes and incomplete group definitions. */
    private List<File> playable() {
        if (moods.isEmpty()) return files;
        LocalDateTime now = LocalDateTime.now();
        ZoneId zone = ZoneId.systemDefault();
        if (!now.toLocalDate().equals(sunDay) || !zone.equals(sunZone)) {
            sunZone = zone;
            sunDay = now.toLocalDate();
            sun = WallpaperMood.sun(sunDay, latitude, longitude, zone);
        }
        return WallpaperMood.select(files, moods,
                WallpaperMood.timeOfDay(now.getHour() * 60 + now.getMinute(), sun[0], sun[1]));
    }

    /**
     * Puts a rotated picture on screen: faded in over the one there, or cut in when nothing can fade or nothing is
     * shown yet. The caller has already announced the next filename before this can emit progress.
     */
    private boolean canFade() {
        // areAnimatorsEnabled: the TV's animator duration scale is 0, so a fade would end the moment it starts anyway.
        return incoming != null && image.getDrawable() != null && ValueAnimator.areAnimatorsEnabled();
    }

    private void show(Bitmap bitmap, Bitmap frosted, boolean fade) {
        if (!fade) {
            image.setImageBitmap(bitmap);
            frostedCurrent = frosted;
            frostedIncoming = null;
            dispatchProgress(1f);
            return;
        }
        incoming.setAlpha(0f);
        incoming.setImageBitmap(bitmap);
        frostedIncoming = frosted;
        incoming.setVisibility(View.VISIBLE);
        dispatchProgress(0f);
        fader.start();
    }

    /** Ends a fade in progress at once (its listener then settles it), or reports the already-settled state. */
    private void land() {
        if (fader != null && fader.isStarted()) {
            fader.end();
        } else {
            dispatchProgress(1f);
        }
    }

    /**
     * After a fade, run to its end or cut short: the new picture moves down to {@link #image}, letting go of the old
     * one, and {@link #incoming} empties and hides again. Both in one main-thread step, so no frame shows a gap.
     */
    private void settle() {
        // The Bitmap moves, not the Drawable. setImageBitmap fills a BitmapDrawable the ImageView keeps for reuse and
        // empties (setBitmap(null)) once the view is handed any other drawable, null included. Handing that drawable
        // itself to image would keep its picture only because getDrawable() happens to make incoming give it up first;
        // instead image takes the picture into a drawable of its own, dropping the old one, before incoming lets go.
        Drawable drawable = incoming.getDrawable();
        Bitmap picture = drawable instanceof BitmapDrawable ? ((BitmapDrawable) drawable).getBitmap() : null;
        if (picture != null) image.setImageBitmap(picture);
        incoming.setImageDrawable(null);
        incoming.setVisibility(View.INVISIBLE);
        frostedCurrent = frostedIncoming;
        frostedIncoming = null;
    }

    private void dispatchProgress(float progress) {
        frostedProgress = Math.max(0f, Math.min(1f, progress));
        if (onProgress != null) onProgress.onWallpaperProgress(frostedProgress);
    }

    private Bitmap frost(Bitmap source) {
        return frostedDock ? blurWallpaper(source) : null;
    }

    static Bitmap blurWallpaper(Bitmap source) {
        if (source == null || source.isRecycled()) return null;
        Bitmap current = source;
        boolean ownsCurrent = false;
        try {
            int longest = Math.max(source.getWidth(), source.getHeight());
            if (longest <= 0) return null;
            int targetWidth = Math.max(1, Math.round(source.getWidth() * 80f / longest));
            int targetHeight = Math.max(1, Math.round(source.getHeight() * 80f / longest));
            while (current.getWidth() > targetWidth || current.getHeight() > targetHeight) {
                int width = Math.max(targetWidth, current.getWidth() / 2);
                int height = Math.max(targetHeight, current.getHeight() / 2);
                Bitmap next = Bitmap.createScaledBitmap(current, width, height, true);
                if (ownsCurrent) current.recycle();
                current = next;
                ownsCurrent = true;
            }
            return blur(current);
        } catch (OutOfMemoryError | RuntimeException ignored) {
            return null;
        } finally {
            if (ownsCurrent) recycle(current);
        }
    }

    /** A two-pass box blur on at most 80 pixels along the long edge. */
    private static Bitmap blur(Bitmap source) {
        int width = source.getWidth(), height = source.getHeight();
        int count = width * height;
        int[] pixels = new int[count];
        int[] horizontal = new int[count];
        source.getPixels(pixels, 0, width, 0, 0, width, height);
        final int radius = 3;
        for (int y = 0; y < height; y++) {
            blurLine(pixels, horizontal, y * width, width, 1, radius);
        }
        int[] result = new int[count];
        for (int x = 0; x < width; x++) blurLine(horizontal, result, x, height, width, radius);
        Bitmap output = Bitmap.createBitmap(width, height, Bitmap.Config.ARGB_8888);
        output.setPixels(result, 0, width, 0, 0, width, height);
        return output;
    }

    /** Blurs one horizontal or vertical line. {@code step} is 1 for rows and the bitmap width for columns. */
    private static void blurLine(int[] source, int[] target, int start, int count, int step, int radius) {
        for (int offset = 0; offset < count; offset++) {
            int first = Math.max(0, offset - radius), last = Math.min(count - 1, offset + radius);
            int alpha = 0, red = 0, green = 0, blue = 0;
            for (int sample = first; sample <= last; sample++) {
                int value = source[start + sample * step];
                alpha += value >>> 24;
                red += value >> 16 & 0xFF;
                green += value >> 8 & 0xFF;
                blue += value & 0xFF;
            }
            int samples = last - first + 1;
            target[start + offset * step] = (alpha / samples << 24) | (red / samples << 16)
                    | (green / samples << 8) | blue / samples;
        }
    }

    private static void recycle(Bitmap bitmap) {
        if (bitmap != null && !bitmap.isRecycled()) bitmap.recycle();
    }

    /** Names plus sizes: enough to notice a different collection without hashing every image. */
    private static String collectionKey(List<File> images) {
        StringBuilder key = new StringBuilder();
        for (File file : images) key.append(file.getName()).append(':').append(file.length()).append(';');
        return key.toString();
    }

    private Bitmap decode(File file) {
        return decode(file, width, height, bitmapConfig);
    }

    static Bitmap decode(File file, int targetWidth, int targetHeight, Bitmap.Config bitmapConfig) {
        try {
            BitmapFactory.Options options = new BitmapFactory.Options();
            options.inJustDecodeBounds = true;
            BitmapFactory.decodeFile(file.getPath(), options);
            int width = options.outWidth, height = options.outHeight;
            if (width <= 0 || height <= 0) return null;
            int sample = WallpaperSize.sampleSize(width, height, targetWidth, targetHeight);
            if (!WallpaperSize.accepted(width / sample, height / sample)) return null;
            options.inJustDecodeBounds = false;
            options.inSampleSize = sample;
            int[] scale = WallpaperSize.coverScale(width / sample, height / sample, targetWidth, targetHeight);
            if (scale != null) {
                options.inScaled = true;
                options.inDensity = scale[0];
                options.inTargetDensity = scale[1];
            }
            options.inPreferredConfig = bitmapConfig;
            return BitmapFactory.decodeFile(file.getPath(), options);
        } catch (Exception | OutOfMemoryError failure) {
            return null;
        }
    }
}
