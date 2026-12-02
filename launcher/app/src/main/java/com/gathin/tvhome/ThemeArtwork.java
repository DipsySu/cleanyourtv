package com.gathin.tvhome;

import android.content.Context;
import android.graphics.Bitmap;
import android.graphics.BitmapFactory;
import android.graphics.BitmapRegionDecoder;
import android.graphics.Canvas;
import android.graphics.ColorFilter;
import android.graphics.LinearGradient;
import android.graphics.Paint;
import android.graphics.PixelFormat;
import android.graphics.Rect;
import android.graphics.RectF;
import android.graphics.Shader;
import android.graphics.drawable.Drawable;

import java.io.File;
import java.io.IOException;

/** Bounded external-theme artwork loader and a 320 by 180 card drawable for the existing banner ImageView. */
final class ThemeArtwork {
    private static final int CARD_W = 320, CARD_H = 180;
    private static final int ANIMAL_WOOD = 0xFF735332, ANIMAL_GRAIN = 0x338F7047, ANIMAL_PINE = 0xFF295E3B;
    private static final int LEGACY_SLATE = 0xFF12272B, LEGACY_JADE = 0xFF1D756A, LEGACY_GOLD = 0xFFD8B86A;
    private static final int ZELDA_TOP = 0xFF4B5C48, ZELDA_BOTTOM = 0xFF304238;
    private static final int ZELDA_EDGE = 0x66D8C18A;
    private static final int GLASS_TOP = 0x4C2F4B68, GLASS_BOTTOM = 0x7815263B;
    private static final int GLASS_EDGE = 0xA6ECF7FF;

    private ThemeArtwork() {}

    /**
     * Loads a validated theme banner once while entries are built. Invalid paths, files, dimensions and decoder
     * failures intentionally look like absent artwork. A #N suffix treats the source as a 4x4 atlas and renders its
     * selected cell over the theme's quiet card ground rather than cropping its sprite.
     */
    static Drawable load(Context context, File directory, String reference, String headerStyle, boolean glassDock) {
        ThemeArtReference.Value value = ThemeArtReference.parse(reference);
        if (value == null || directory == null || !directory.isDirectory()) return null;
        File file = new File(directory, value.path);
        if (!safeFile(directory, file) || file.length() <= 0 || file.length() > ThemeArtReference.MAX_FILE_BYTES) return null;
        try {
            BitmapFactory.Options bounds = new BitmapFactory.Options();
            bounds.inJustDecodeBounds = true;
            BitmapFactory.decodeFile(file.getPath(), bounds);
            if (!ThemeArtReference.safeBounds(bounds.outWidth, bounds.outHeight) || !value.fits(bounds.outWidth, bounds.outHeight)) return null;
            Bitmap bitmap;
            if (value.cell >= 0 || value.hasRegion()) {
                int left = value.hasRegion() ? value.x : ThemeArtReference.cellLeft(bounds.outWidth, value.cell);
                int top = value.hasRegion() ? value.y : ThemeArtReference.cellTop(bounds.outHeight, value.cell);
                int right = value.hasRegion() ? value.x + value.width : ThemeArtReference.cellRight(bounds.outWidth, value.cell);
                int bottom = value.hasRegion() ? value.y + value.height : ThemeArtReference.cellBottom(bounds.outHeight, value.cell);
                int longest = Math.max(right - left, bottom - top);
                BitmapFactory.Options options = sampled(longest, 512);
                BitmapRegionDecoder decoder = BitmapRegionDecoder.newInstance(file.getPath(), false);
                try { bitmap = decoder.decodeRegion(new Rect(left, top, right, bottom), options); }
                finally { decoder.recycle(); }
            } else {
                BitmapFactory.Options options = sampled(Math.max(bounds.outWidth, bounds.outHeight), 768);
                bitmap = BitmapFactory.decodeFile(file.getPath(), options);
            }
            if (bitmap == null || bitmap.getWidth() <= 0 || bitmap.getHeight() <= 0) return null;
            boolean animal = HeaderStyle.ANIMAL_CROSSING.equals(headerStyle);
            boolean zelda = HeaderStyle.ZELDA.equals(headerStyle);
            boolean fit = !ThemeArtReference.fullBleed(value, bitmap.hasAlpha());
            // Glass theme exports carry only a transparent character layer. The drawable below paints its own
            // translucent ground, so the wallpaper and the dock's frosted tray stay visible under every card.
            boolean glass = glassSource(value, bitmap.hasAlpha(), glassDock);
            return new CardArtwork(bitmap, fit, animal, zelda, glass);
        } catch (IOException | RuntimeException | OutOfMemoryError ignored) {
            return null;
        }
    }

    /**
     * The decoded picture behind a full-bleed theme banner, or null for any other drawable. The card shows only its
     * centre, so AppAdapter samples this whole picture for the ambient glow, as it did the banners the APK bundled.
     */
    static Bitmap fullBleedBitmap(Drawable drawable) {
        if (!(drawable instanceof CardArtwork)) return null;
        CardArtwork card = (CardArtwork) drawable;
        return card.fit ? null : card.bitmap;
    }

    /** True only for a transparent full-card theme layer whose ground belongs to the glass drawable. */
    static boolean isGlassCard(Drawable drawable) {
        return drawable instanceof CardArtwork && ((CardArtwork) drawable).glass;
    }

    /** Glass cards only accept their own complete transparent character layer, never an atlas or a crop. */
    static boolean glassSource(ThemeArtReference.Value value, boolean hasAlpha, boolean glassDock) {
        return glassDock && hasAlpha && value != null && value.cell < 0 && !value.hasRegion();
    }

    /**
     * A card's PixelFormat: a full-bleed card at full alpha is covered by its opaque picture, so AppAdapter drops the
     * tile background under it, as for an opaque bundled banner. A fitted card shows its ground and is translucent.
     */
    static int opacity(boolean fit, int alpha) {
        return !fit && alpha == 255 ? PixelFormat.OPAQUE : PixelFormat.TRANSLUCENT;
    }

    private static BitmapFactory.Options sampled(int longest, int cap) {
        BitmapFactory.Options options = new BitmapFactory.Options();
        options.inSampleSize = ThemeArtReference.sampleFor(longest, cap);
        options.inPreferredConfig = Bitmap.Config.ARGB_8888;
        return options;
    }

    private static boolean safeFile(File directory, File file) {
        try {
            File banners = new File(directory, "banners");
            return file.isFile() && file.getCanonicalPath().startsWith(banners.getCanonicalPath() + File.separator);
        } catch (IOException ignored) { return false; }
    }

    /** A static themed ground means transparent sprites never inherit black bars or an app icon. */
    private static final class CardArtwork extends Drawable {
        private final Bitmap bitmap;
        private final boolean fit, animal, zelda, glass;
        private final Paint ground = new Paint(Paint.ANTI_ALIAS_FLAG);
        private final Paint grain = new Paint(Paint.ANTI_ALIAS_FLAG);
        private final Paint art = new Paint(Paint.ANTI_ALIAS_FLAG | Paint.FILTER_BITMAP_FLAG);
        private final Rect source;
        private final RectF destination = new RectF();
        private final RectF innerEdge = new RectF();
        private int alpha = 255;
        private LinearGradient zeldaGround;
        private LinearGradient glassGround, glassSheen;

        CardArtwork(Bitmap bitmap, boolean fit, boolean animal, boolean zelda, boolean glass) {
            this.bitmap = bitmap; this.fit = fit; this.animal = animal; this.zelda = zelda; this.glass = glass;
            source = new Rect(0, 0, bitmap.getWidth(), bitmap.getHeight());
        }

        @Override protected void onBoundsChange(Rect bounds) {
            if (zelda && bounds.width() > 0 && bounds.height() > 0) {
                zeldaGround = new LinearGradient(bounds.left, bounds.top, bounds.right, bounds.bottom,
                        ZELDA_TOP, ZELDA_BOTTOM, Shader.TileMode.CLAMP);
            } else {
                zeldaGround = null;
            }
            if (glass && bounds.width() > 0 && bounds.height() > 0) {
                glassGround = new LinearGradient(bounds.left, bounds.top, bounds.right, bounds.bottom,
                        GLASS_TOP, GLASS_BOTTOM, Shader.TileMode.CLAMP);
                glassSheen = new LinearGradient(bounds.left, bounds.top, bounds.left, bounds.top + bounds.height() * .48f,
                        0x54FFFFFF, 0x00FFFFFF, Shader.TileMode.CLAMP);
            } else {
                glassGround = null;
                glassSheen = null;
            }
        }

        @Override public void draw(Canvas canvas) {
            Rect b = getBounds();
            // A full-bleed picture covers the whole card, so its ground would only be painted over on every frame.
            if (fit) drawGround(canvas, b);
            float width = b.width(), height = b.height();
            if (width <= 0 || height <= 0) return;
            float scale = fit ? (glass ? Math.min(width / source.width(), height / source.height())
                    : Math.min(width * .9f / source.width(), height * .9f / source.height()))
                    : Math.max(width / source.width(), height / source.height());
            float w = source.width() * scale, h = source.height() * scale;
            destination.set(b.centerX() - w / 2, b.centerY() - h / 2, b.centerX() + w / 2, b.centerY() + h / 2);
            // A card that reports itself opaque must not leave a float-rounding sliver of its bounds uncovered.
            if (!fit) destination.union(b.left, b.top, b.right, b.bottom);
            canvas.drawBitmap(bitmap, source, destination, art);
        }

        private void drawGround(Canvas canvas, Rect b) {
            if (glass) {
                drawGlassGround(canvas, b);
                return;
            }
            ground.setStyle(Paint.Style.FILL);
            ground.setShader(null);
            ground.setColor(animal ? ANIMAL_WOOD : LEGACY_SLATE);
            setAlpha(ground, animal ? ANIMAL_WOOD : LEGACY_SLATE);
            if (zelda) {
                if (zeldaGround == null) onBoundsChange(b);
                ground.setShader(zeldaGround);
            }
            canvas.drawRect(b, ground);
            if (animal) {
                grain.setColor(ANIMAL_GRAIN); setAlpha(grain, ANIMAL_GRAIN); grain.setStrokeWidth(Math.max(1, b.height() / 22f));
                for (int i = 1; i <= 4; i++) {
                    float y = b.top + b.height() * i / 5f;
                    canvas.drawLine(b.left, y, b.right, y - b.height() * .04f, grain);
                }
                grain.setColor(ANIMAL_PINE); setAlpha(grain, ANIMAL_PINE); grain.setStyle(Paint.Style.FILL);
                canvas.drawCircle(b.right - b.width() * .08f, b.top + b.height() * .18f, Math.max(2, b.height() * .035f), grain);
            } else if (zelda) {
                float inset = Math.max(2, b.height() * .025f);
                innerEdge.set(b.left + inset, b.top + inset, b.right - inset, b.bottom - inset);
                grain.setStyle(Paint.Style.STROKE);
                grain.setStrokeWidth(Math.max(1, b.height() / 90f));
                grain.setColor(ZELDA_EDGE);
                setAlpha(grain, ZELDA_EDGE);
                canvas.drawRoundRect(innerEdge, b.height() * .07f, b.height() * .07f, grain);
            } else {
                grain.setStyle(Paint.Style.STROKE); grain.setStrokeWidth(Math.max(1, b.height() / 45f)); grain.setColor(LEGACY_JADE); setAlpha(grain, LEGACY_JADE);
                canvas.drawRect(b.left + 2, b.top + 2, b.right - 2, b.bottom - 2, grain);
                grain.setColor(LEGACY_GOLD); setAlpha(grain, LEGACY_GOLD);
                float x = b.left + b.width() * .07f, y = b.top + b.height() * .16f, s = b.height() * .065f;
                canvas.drawLine(x, y, x + s, y, grain); canvas.drawLine(x, y, x, y + s, grain);
                x = b.right - b.width() * .07f; y = b.bottom - b.height() * .16f;
                canvas.drawLine(x, y, x - s, y, grain); canvas.drawLine(x, y, x, y - s, grain);
            }
        }

        /** Bright enough to separate the cards at TV distance while still revealing the frosted dock behind them. */
        private void drawGlassGround(Canvas canvas, Rect b) {
            if (glassGround == null || glassSheen == null) onBoundsChange(b);
            ground.setStyle(Paint.Style.FILL);
            ground.setShader(glassGround);
            ground.setAlpha(alpha);
            canvas.drawRect(b, ground);
            ground.setShader(glassSheen);
            ground.setAlpha(alpha);
            canvas.drawRect(b, ground);
            float inset = Math.max(1.5f, b.height() * .024f);
            innerEdge.set(b.left + inset, b.top + inset, b.right - inset, b.bottom - inset);
            grain.setStyle(Paint.Style.STROKE);
            grain.setStrokeWidth(Math.max(1f, b.height() / 88f));
            grain.setColor(GLASS_EDGE);
            setAlpha(grain, GLASS_EDGE);
            canvas.drawRoundRect(innerEdge, b.height() * .09f, b.height() * .09f, grain);
        }

        private void setAlpha(Paint paint, int sourceColor) { paint.setAlpha(((sourceColor >>> 24) & 0xff) * alpha / 255); }
        @Override public void setAlpha(int alpha) { this.alpha = alpha; ground.setAlpha(alpha); grain.setAlpha(alpha); art.setAlpha(alpha); invalidateSelf(); }
        @Override public void setColorFilter(ColorFilter filter) { ground.setColorFilter(filter); grain.setColorFilter(filter); art.setColorFilter(filter); invalidateSelf(); }
        @Override public int getOpacity() { return opacity(fit, alpha); }
        @Override public int getIntrinsicWidth() { return CARD_W; }
        @Override public int getIntrinsicHeight() { return CARD_H; }
    }
}
