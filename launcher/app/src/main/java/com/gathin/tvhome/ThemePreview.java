package com.gathin.tvhome;

import android.content.Context;
import android.content.Intent;
import android.graphics.Bitmap;
import android.graphics.Canvas;
import android.graphics.Typeface;
import android.graphics.drawable.Drawable;
import android.graphics.drawable.GradientDrawable;
import android.text.format.DateFormat;
import android.util.AttributeSet;
import android.util.DisplayMetrics;
import android.util.Log;
import android.view.Gravity;
import android.view.LayoutInflater;
import android.widget.FrameLayout;
import android.widget.ImageView;
import android.widget.LinearLayout;
import android.widget.TextClock;
import android.widget.TextView;

import androidx.recyclerview.widget.GridLayoutManager;
import androidx.recyclerview.widget.RecyclerView;

import java.io.File;
import java.io.IOException;
import java.time.LocalDateTime;
import java.time.ZoneId;
import java.util.Collections;
import java.util.List;
import java.util.concurrent.ExecutorService;

/**
 * A read-only Home snapshot. Only the latest focused pack is drawn. The detached scene never
 * attaches clocks, registers receivers, takes focus or starts a wallpaper rotation.
 */
public final class ThemePreview extends LinearLayout {
    private static final int[] PERIODS = {R.string.theme_morning, R.string.theme_afternoon, R.string.theme_night};
    private final ImageView image;
    private final TextView caption;
    private final float density;
    private volatile int generation;
    private ThemeStore.Entry entry;
    private ExecutorService worker;
    private int period = -1;
    private boolean scheduled;

    public ThemePreview(Context context, AttributeSet attrs) {
        super(context, attrs);
        density = getResources().getDisplayMetrics().density;
        setOrientation(VERTICAL);
        setGravity(Gravity.CENTER);
        image = new ImageView(context) {
            @Override protected void onMeasure(int width, int height) {
                int w = MeasureSpec.getSize(width);
                setMeasuredDimension(w, w * 9 / 16);
            }
        };
        GradientDrawable frame = new GradientDrawable();
        frame.setCornerRadius(12 * density);
        frame.setColor(0xff14191f);
        image.setBackground(frame);
        image.setClipToOutline(true);
        image.setScaleType(ImageView.ScaleType.FIT_CENTER);
        addView(image, new LayoutParams(-1, -2));
        caption = new TextView(context);
        caption.setGravity(Gravity.CENTER);
        caption.setTextColor(0xffd7dbe3);
        caption.setTextSize(15);
        caption.setPadding(0, (int) (12 * density), 0, 0);
        addView(caption, new LayoutParams(-1, -2));
        image.setOnClickListener(v -> cycle(1));
        image.setFocusable(false);
    }

    void show(ThemeStore.Entry pack, ExecutorService executor) {
        entry = pack;
        worker = executor;
        period = -1;
        scheduled = false;
        caption.setText(R.string.theme_preview);
        image.setAlpha(.45f);
        requestRender();
    }

    boolean cycle(int delta) {
        if (!scheduled) return false;
        period = Math.floorMod(period + delta, PERIODS.length);
        requestRender();
        return true;
    }

    private void requestRender() {
        final int ticket = ++generation;
        final ThemeStore.Entry pack = entry;
        final int slot = period;
        postDelayed(() -> {
            if (ticket != generation || worker.isShutdown()) return;
            worker.execute(() -> {
                if (ticket != generation) return;
                try {
                    Scene scene = new Scene(getContext(), pack, slot);
                    if (ticket != generation) return;
                    post(() -> {
                        if (ticket != generation) return;
                        try {
                            image.setImageBitmap(scene.draw(ThemePreview.this, density));
                            image.setAlpha(1f);
                            period = scene.slot;
                            scheduled = !scene.cfg.wallpaperMoods.isEmpty();
                            String layout = getResources().getString(R.string.preview_layout,
                                    scene.cfg.columns, scene.cfg.rowsBelowDock);
                            boolean picker = getId() != R.id.homePreview;
                            String time = getResources().getString(PERIODS[period]);
                            String periodLabel = getResources().getString(R.string.preview_period, time, scene.count);
                            caption.setText(!scheduled ? layout : picker ? periodLabel : time + "  ·  " + layout);
                            image.setClickable(picker && scheduled);
                        } catch (RuntimeException | OutOfMemoryError e) { failed(e); }
                    });
                } catch (IOException | RuntimeException | OutOfMemoryError e) {
                    post(() -> { if (ticket == generation) failed(e); });
                }
            });
        }, 90);
    }

    private void failed(Throwable error) {
        Log.w("TvHome.Preview", "Unable to render theme", error);
        image.setImageDrawable(null);
        caption.setText(R.string.theme_preview_failed);
    }

    @Override protected void onDetachedFromWindow() {
        ++generation;
        image.setImageDrawable(null);
        super.onDetachedFromWindow();
    }

    private static final class Scene {
        final Config cfg;
        final int dock, slot, count;
        final AppAdapter adapter;
        final String filename;
        final Bitmap wallpaper, frost;
        final Drawable coin;
        final Typeface font;
        final boolean hasInputs;

        Scene(Context context, ThemeStore.Entry pack, int requested) throws IOException {
            cfg = Config.preview(context, pack);
            hasInputs = !cfg.sourcePanelService.isEmpty() || (!cfg.liveTvPackage.isEmpty()
                    && context.getPackageManager().getLeanbackLaunchIntentForPackage(cfg.liveTvPackage) != null)
                    || context.getPackageManager().hasSystemFeature(android.content.pm.PackageManager.FEATURE_LIVE_TV);
            dock = cfg.dockRow ? cfg.dockColumns : cfg.columns;
            LocalDateTime now = LocalDateTime.now();
            int[] sun = WallpaperMood.sun(now.toLocalDate(), context.getString(R.string.latitude),
                    context.getString(R.string.longitude), ZoneId.systemDefault());
            String actual = WallpaperMood.timeOfDay(now.getHour() * 60 + now.getMinute(), sun[0], sun[1]);
            slot = requested >= 0 ? requested : java.util.Arrays.asList(WallpaperMood.ALL).indexOf(actual);
            List<File> files = WallpaperMood.select(cfg.wallpapers, cfg.wallpaperMoods, WallpaperMood.ALL[slot]);
            count = files.size();
            String last = pack.id.equals(ThemeStore.activeId(context))
                    ? context.getSharedPreferences("wallpaper_rotation", Context.MODE_PRIVATE).getString("image", "") : "";
            Bitmap picture = null;
            String name = "";
            if (cfg.wallpaperEnabled && !files.isEmpty()) {
                int first = 0;
                for (int i = 0; i < count; i++) if (files.get(i).getName().equals(last)) first = i;
                for (int i = 0; i < count && picture == null; i++) {
                    File file = files.get((first + i) % count);
                    picture = WallpaperPlayer.decode(file, 960, 540, Bitmap.Config.ARGB_8888);
                    if (picture != null) name = file.getName();
                }
            }
            filename = name;
            wallpaper = picture;
            frost = cfg.dockGlass ? WallpaperPlayer.blurWallpaper(picture) : null;
            coin = HeaderStyle.ODYSSEY.equals(cfg.headerStyle)
                    ? OdysseyHeader.coin(context, cfg.themeDirectory, HeaderStyle.coin(cfg.wallpaperCoins, filename)) : null;
            font = cfg.clockFont.isEmpty() ? null : ThemeTypeface.load(cfg.themeDirectory, cfg.clockFont, cfg.clockFontAxes);
            // No observers until the UI thread attaches the prepared adapter to the detached grid.
            adapter = new AppAdapter(context, null, dock, cfg);
            Order saved = Order.load(Order.file(context));
            if (!Order.applies(saved, cfg.dockApps)) saved = null;
            adapter.setSavedOrder(Order.ranks(saved));
            File owner = DockChoice.file(context);
            if (saved != null && saved.legacyDock != null && !owner.exists()) adapter.setLegacyOrder(Order.ranks(saved));
            adapter.setDock(DockChoice.effective(DockChoice.load(owner), cfg.dockApps));
            adapter.reload(Collections.emptyList(), context.getPackageManager().queryIntentActivities(
                    new Intent(Intent.ACTION_MAIN).addCategory(Intent.CATEGORY_LEANBACK_LAUNCHER), 0));
        }

        Bitmap draw(ThemePreview parent, float density) {
            Context context = parent.getContext();
            FrameLayout root = (FrameLayout) LayoutInflater.from(context).inflate(R.layout.activity_main, parent, false);
            root.setLayoutDirection(parent.getLayoutDirection());
            root.setTextDirection(TEXT_DIRECTION_LOCALE);
            root.setDescendantFocusability(FOCUS_BLOCK_DESCENDANTS);
            root.setBackgroundColor(cfg.backgroundColor);
            if (wallpaper != null) {
                ImageView wall = new ImageView(context);
                wall.setScaleType(ImageView.ScaleType.CENTER_CROP);
                wall.setImageBitmap(wallpaper);
                wall.setColorFilter((cfg.wallpaperDim * 255 / 100) << 24);
                root.addView(wall, 0, new FrameLayout.LayoutParams(-1, -1));
            }
            ((SkyView) root.findViewById(R.id.sky)).setIntensity(cfg.skyIntensity);
            header(context, root);
            RecyclerView grid = root.findViewById(R.id.grid);
            GridLayoutManager layout = new GridLayoutManager(context, GridGeometry.spanCount(dock, cfg.columns));
            layout.setSpanSizeLookup(new GridLayoutManager.SpanSizeLookup() {
                @Override public int getSpanSize(int position) {
                    return adapter.isLibraryAt(position) ? GridGeometry.footerSpan(dock, cfg.columns)
                            : GridGeometry.spanAt(position, dock, cfg.columns, cfg.dockRow);
                }
            });
            grid.setLayoutDirection(context.getResources().getBoolean(R.bool.rtl_app_grid)
                    ? LAYOUT_DIRECTION_RTL : LAYOUT_DIRECTION_LTR);
            grid.setLayoutManager(layout);
            grid.setItemAnimator(null);
            if (cfg.dockRow) {
                DockDecoration tray = new DockDecoration(dock, density, cfg.cinematicHome, cfg.alwaysShowNames,
                        cfg.dockEvenPadding, frost == null ? null : () -> frost, root);
                tray.setTint(DockTint.of(cfg.wallpaperTints, filename));
                grid.addItemDecoration(tray);
            }
            DisplayMetrics display = context.getResources().getDisplayMetrics();
            int width = display.widthPixels, height = display.heightPixels;
            int w = MeasureSpec.makeMeasureSpec(width, MeasureSpec.EXACTLY);
            int h = MeasureSpec.makeMeasureSpec(height, MeasureSpec.EXACTLY);
            root.measure(w, h);
            int inner = grid.getMeasuredWidth() - grid.getPaddingLeft() - grid.getPaddingRight();
            int top = AppAdapter.gridTop(cfg, inner, grid.getMeasuredHeight(),
                    root.findViewById(R.id.hero).getMeasuredHeight(), density);
            grid.setPadding(grid.getPaddingLeft(), top, grid.getPaddingRight(), grid.getPaddingBottom());
            grid.setAdapter(adapter);
            root.measure(w, h);
            root.layout(0, 0, width, height);
            float scale = Math.min(960f / width, 540f / height);
            Bitmap result = Bitmap.createBitmap(Math.round(width * scale), Math.round(height * scale), Bitmap.Config.ARGB_8888);
            Canvas canvas = new Canvas(result);
            canvas.scale(scale, scale);
            root.draw(canvas);
            grid.setAdapter(null);
            return result;
        }

        private void header(Context context, FrameLayout root) {
            for (int id : new int[]{R.id.clock, R.id.ampm, R.id.date}) {
                TextClock clock = root.findViewById(id);
                CharSequence format = DateFormat.is24HourFormat(context) ? clock.getFormat24Hour() : clock.getFormat12Hour();
                if (format != null) clock.setText(DateFormat.format(format, System.currentTimeMillis()));
            }
            String text = context.getString(MainActivity.greetingAt(LocalDateTime.now().getHour()));
            if (!cfg.greetingName.isEmpty()) text = context.getString(R.string.greeting_with_name, text, cfg.greetingName);
            if (coin != null || WorldHeader.matches(cfg.headerStyle))
                text = HeaderStyle.greeting(HeaderStyle.kingdom(cfg.wallpaperNames, filename), text);
            ((TextView) root.findViewById(R.id.greeting)).setText(text);
            if (!hasInputs) root.findViewById(R.id.btnInputs).setVisibility(GONE);
            if (!cfg.reorderButton) root.findViewById(R.id.btnReorder).setVisibility(GONE);
            if (!cfg.showNetworkPill) root.findViewById(R.id.btnWifi).setVisibility(GONE);
            if (!cfg.libraryButton || !cfg.appLibrary) root.findViewById(R.id.btnLibraryTop).setVisibility(GONE);
            TextView network = root.findViewById(R.id.btnWifi);
            // A detached single-line label has no scroll pass to centre its text in the visible viewport.
            network.setHorizontallyScrolling(false);
            if (cfg.iconOnlyButtons) {
                if (cfg.wifiLabelWidth <= 0) MainActivity.makeIconOnly(network);
                else network.setMaxWidth(Math.round(cfg.wifiLabelWidth * context.getResources().getDisplayMetrics().density));
                MainActivity.makeIconOnly(root.findViewById(R.id.btnSettings));
            }
            if (coin != null) {
                OdysseyHeader.applyHeader(root, coin, font);
                OdysseyHeader.applyPills(root);
            } else {
                if (WorldHeader.matches(cfg.headerStyle)) {
                    WorldHeader.applyHeader(root, cfg.headerStyle);
                    WorldHeader.applyPills(root, cfg.headerStyle);
                }
                if (font != null) ((TextView) root.findViewById(R.id.clock)).setTypeface(font);
            }
        }
    }
}
