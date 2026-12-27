package com.gathin.tvhome;

import android.graphics.Bitmap;
import android.graphics.BitmapShader;
import android.graphics.Canvas;
import android.graphics.Color;
import android.graphics.LinearGradient;
import android.graphics.Matrix;
import android.graphics.Paint;
import android.graphics.Rect;
import android.graphics.RectF;
import android.graphics.Shader;
import android.view.View;

import androidx.annotation.NonNull;
import androidx.recyclerview.widget.RecyclerView;

/**
 * Draws a softly shaded tray behind the independent dock row and adds breathing room below it. WallpaperPlayer owns
 * timing: MainActivity calls {@link #beginTint}, then forwards its actual wallpaper alpha to {@link #setProgress}.
 * The tray remains a single gradient throughout that transition. This avoids blending two already-transparent trays,
 * which made the band visibly lose opacity at the middle of a fade.
 */
public class DockDecoration extends RecyclerView.ItemDecoration {

    /** The six colours which make one tray look. Keeping them together makes an in-between look pure ARGB arithmetic. */
    private static final class Colours {
        int bandTop;
        int bandBottom;
        int edgeTop;
        int edgeBottom;
        int shadeTop;
        int shadeBottom;

        void set(int tint, boolean translucent) {
            if (tint != DockTint.NONE) {
                bandTop = DockTint.bandTop(tint);
                bandBottom = DockTint.bandBottom(tint);
                edgeTop = DockTint.edgeTop(tint);
                edgeBottom = DockTint.edgeBottom(tint);
                shadeTop = 0;
                shadeBottom = 0;
            } else {
                bandTop = DockTint.darkBandTop(translucent);
                bandBottom = DockTint.darkBandBottom(translucent);
                edgeTop = DockTint.darkEdgeTop();
                edgeBottom = DockTint.darkEdgeBottom();
                shadeTop = 0;
                shadeBottom = DockTint.darkShadeBottom();
            }
        }

        void copyFrom(Colours other) {
            bandTop = other.bandTop;
            bandBottom = other.bandBottom;
            edgeTop = other.edgeTop;
            edgeBottom = other.edgeBottom;
            shadeTop = other.shadeTop;
            shadeBottom = other.shadeBottom;
        }

        void blend(Colours from, Colours to, float progress) {
            bandTop = DockTint.interpolate(from.bandTop, to.bandTop, progress);
            bandBottom = DockTint.interpolate(from.bandBottom, to.bandBottom, progress);
            edgeTop = DockTint.interpolate(from.edgeTop, to.edgeTop, progress);
            edgeBottom = DockTint.interpolate(from.edgeBottom, to.edgeBottom, progress);
            shadeTop = DockTint.interpolate(from.shadeTop, to.shadeTop, progress);
            shadeBottom = DockTint.interpolate(from.shadeBottom, to.shadeBottom, progress);
        }

        boolean sameAs(Colours other) {
            return bandTop == other.bandTop && bandBottom == other.bandBottom && edgeTop == other.edgeTop
                    && edgeBottom == other.edgeBottom && shadeTop == other.shadeTop && shadeBottom == other.shadeBottom;
        }
    }

    private final int dockSize;
    private final float density;
    private final RectF rect = new RectF();
    private final RectF localRect = new RectF();
    private final boolean translucent;
    private final Colours shown = new Colours();
    private final Colours start = new Colours();
    private final Colours target = new Colours();
    private boolean fading;
    private float shaderHeight = -1;
    private float glassShaderHeight = -1;
    private final int[] shaderColours = new int[6];
    private final Paint band = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Paint edge;
    private final Paint shade = new Paint(Paint.ANTI_ALIAS_FLAG);
    /** The optional wallpaper-derived material for themes that opt into a visibly frosted dock. */
    interface FrostSource {
        Bitmap frostedCurrent();
        default Bitmap frostedIncoming() { return null; }
        default float frostedProgress() { return 1f; }
    }

    private final FrostSource frostSource;
    private final View wallpaperRoot;
    private final Paint frost = new Paint(Paint.ANTI_ALIAS_FLAG | Paint.FILTER_BITMAP_FLAG);
    private final Paint glassMaterial = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Paint glassTint = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Paint glassReflection = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Paint glassShade = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Paint glassEdge;
    private final Matrix frostMatrix = new Matrix();
    private final int[] parentLocation = new int[2];
    private final int[] rootLocation = new int[2];
    private Bitmap frostedCurrent;
    private Bitmap frostedIncoming;
    private BitmapShader currentFrostShader;
    private BitmapShader incomingFrostShader;

    /** Extra band below the tiles for their names (always_show_names), in px. */
    private final float namesRoom;
    private final boolean evenPadding;

    /**
     * @param translucent the cinematic shelf's band: the artwork and the glow show through it.
     * @param names       the dock tiles show their names, so the band reaches down over them.
     */
    DockDecoration(int dockSize, float density, boolean translucent, boolean names, boolean evenPadding,
                   FrostSource frostSource, View wallpaperRoot) {
        this.dockSize = dockSize;
        this.density = density;
        this.translucent = translucent;
        this.namesRoom = names ? 22 * density : 0;
        this.evenPadding = evenPadding;
        this.frostSource = frostSource;
        this.wallpaperRoot = wallpaperRoot;
        edge = new Paint(Paint.ANTI_ALIAS_FLAG);
        edge.setStyle(Paint.Style.STROKE);
        edge.setStrokeWidth(density);
        glassEdge = new Paint(Paint.ANTI_ALIAS_FLAG);
        glassEdge.setStyle(Paint.Style.STROKE);
        glassEdge.setStrokeWidth(density);
        shown.set(DockTint.NONE, translucent);
        target.copyFrom(shown);
    }

    /** The tray and tile curves share a centre when the outer radius includes the intervening padding. */
    static float radiusPx(float tileRadiusPx, float paddingPx) {
        return tileRadiusPx + paddingPx;
    }

    static float evenPaddingPx(int innerWidthPx, int columns, int tileWidthPx, float roomPx) {
        float gap = columns > 0 ? innerWidthPx / (float) columns - tileWidthPx : 0f;
        return Math.max(0f, Math.min(gap, roomPx));
    }

    @Override
    public void getItemOffsets(@NonNull Rect outRect, @NonNull View view, @NonNull RecyclerView parent,
                               @NonNull RecyclerView.State state) {
        int pos = parent.getChildAdapterPosition(view);
        if (pos >= 0 && pos < dockSize) {
            outRect.top = (int) (6 * density);
            outRect.bottom = (int) (12 * density);
        }
    }

    @Override
    public void onDraw(@NonNull Canvas c, @NonNull RecyclerView parent, @NonNull RecyclerView.State state) {
        boolean any = false;
        int cardWidth = 0;
        for (int i = 0; i < parent.getChildCount(); i++) {
            View child = parent.getChildAt(i);
            int pos = parent.getChildAdapterPosition(child);
            if (pos < 0 || pos >= dockSize) continue;
            RecyclerView.ViewHolder vh = parent.getChildViewHolder(child);
            View card = vh instanceof AppAdapter.Holder ? ((AppAdapter.Holder) vh).card : child.findViewById(R.id.card);
            if (card == null) continue;
            float l = child.getLeft() + card.getLeft();
            float t = child.getTop() + card.getTop() + child.getTranslationY();
            float r = l + card.getWidth();
            float b = t + card.getHeight();
            cardWidth = card.getWidth();
            if (!any) {
                rect.set(l, t, r, b);
                any = true;
            } else {
                rect.union(l, t, r, b);
            }
        }
        if (!any) return;
        float pad = 14 * density;
        // The band can only draw inside the grid, and the first and last dock tiles sit 12dp in from its edges.
        float side = Math.max(0f, Math.min(pad, Math.min(rect.left, parent.getWidth() - rect.right) - density));
        float radius = AppAdapter.cornerRadius(cardWidth, density);
        if (evenPadding) {
            int inner = parent.getWidth() - parent.getPaddingLeft() - parent.getPaddingRight();
            float room = Math.min(rect.top, Math.min(rect.left, parent.getWidth() - rect.right)) - density;
            float even = evenPaddingPx(inner, dockSize, cardWidth, room);
            rect.inset(-even, -even);
            radius = radiusPx(radius, even);
        } else {
            rect.inset(-side, -pad);
            radius = radiusPx(radius, Math.min(pad, side));
        }
        rect.bottom += namesRoom;
        localRect.set(0, 0, rect.width(), rect.height());
        c.save();
        c.translate(rect.left, rect.top);
        boolean frosted = frostSource != null && updateFrostShaders(parent);
        if (frosted) {
            updateGlassShaders(rect.height());
            drawFrostedGlass(c, radius);
        } else {
            updateNormalShaders(rect.height());
            c.drawRoundRect(localRect, radius, radius, band);
            if (shown.shadeBottom != 0) c.drawRoundRect(localRect, radius, radius, shade);
            c.drawRoundRect(localRect, radius, radius, edge);
        }
        c.restore();
    }

    /** Sets a tray look at once, first landing any in-flight transition. */
    boolean setTint(int baseColor) {
        endFade();
        target.set(baseColor, translucent);
        if (shown.sameAs(target)) return frostSource != null;
        shown.copyFrom(target);
        return true;
    }

    /** Starts a transition from the current rendered colours to {@code baseColor}; the caller supplies progress. */
    boolean beginTint(int baseColor) {
        endFade();
        target.set(baseColor, translucent);
        if (shown.sameAs(target)) return frostSource != null;
        start.copyFrom(shown);
        fading = true;
        return true;
    }

    /** Applies WallpaperPlayer's eased alpha. This makes no animations and allocates no bitmap or offscreen buffer. */
    boolean setProgress(float progress) {
        if (!fading) return frostSource != null;
        float clamped = Math.max(0f, Math.min(1f, progress));
        shown.blend(start, target, clamped);
        if (clamped >= 1f) fading = false;
        return true;
    }

    /** Lands the tray on its target after wallpaper stop, cancellation, or destruction. */
    void endFade() {
        if (fading) setProgress(1f);
    }

    /** Builds only the small shader objects necessary for a changed height or colour; no bitmap/buffer is used. */
    private void updateNormalShaders(float height) {
        if (height == shaderHeight && shaderColours[0] == shown.bandTop && shaderColours[1] == shown.bandBottom
                && shaderColours[2] == shown.edgeTop && shaderColours[3] == shown.edgeBottom
                && shaderColours[4] == shown.shadeTop && shaderColours[5] == shown.shadeBottom) return;
        shaderHeight = height;
        shaderColours[0] = shown.bandTop;
        shaderColours[1] = shown.bandBottom;
        shaderColours[2] = shown.edgeTop;
        shaderColours[3] = shown.edgeBottom;
        shaderColours[4] = shown.shadeTop;
        shaderColours[5] = shown.shadeBottom;
        band.setShader(new LinearGradient(0, 0, 0, height, shown.bandTop, shown.bandBottom, Shader.TileMode.CLAMP));
        edge.setShader(new LinearGradient(0, 0, 0, height, shown.edgeTop, shown.edgeBottom, Shader.TileMode.CLAMP));
        shade.setShader(new LinearGradient(0, height * 0.65f, 0, height,
                shown.shadeTop, shown.shadeBottom, Shader.TileMode.CLAMP));
    }

    /** Frosted material has fixed highlights and shade. Only its small tint paint changes during a wallpaper fade. */
    private void updateGlassShaders(float height) {
        glassTint.setColor(Color.argb(38, Color.red(shown.bandTop), Color.green(shown.bandTop), Color.blue(shown.bandTop)));
        if (height == glassShaderHeight) return;
        glassShaderHeight = height;
        // The normal tray stays exactly as it was. Frosted themes use the wallpaper texture below a thinner coloured
        // veil, a pale reflected top edge and a darker lower third for readable app names.
        glassMaterial.setShader(new LinearGradient(0, 0, 0, height,
                0x1FFFFFFF, 0x4F000000, Shader.TileMode.CLAMP));
        glassReflection.setShader(new LinearGradient(0, 0, 0, height,
                new int[]{0x38FFFFFF, 0x12FFFFFF, 0x00000000}, new float[]{0f, .28f, .57f}, Shader.TileMode.CLAMP));
        glassShade.setShader(new LinearGradient(0, height * .52f, 0, height,
                0x00000000, 0x68000000, Shader.TileMode.CLAMP));
        glassEdge.setShader(new LinearGradient(0, 0, 0, height,
                0x91FFFFFF, 0x2BFFFFFF, Shader.TileMode.CLAMP));
    }

    /**
     * The wallpaper player prepares these tiny textures once per image. Here we only keep their shaders and move the
     * matrix as RecyclerView lays out or scrolls, avoiding a full-screen offscreen layer or per-frame bitmap work.
     */
    private boolean updateFrostShaders(RecyclerView parent) {
        Bitmap current = frostSource.frostedCurrent();
        if (current == null || wallpaperRoot == null || wallpaperRoot.getWidth() <= 0 || wallpaperRoot.getHeight() <= 0) {
            clearFrostShaders();
            return false;
        }
        Bitmap incoming = frostSource.frostedIncoming();
        if (current != frostedCurrent) {
            frostedCurrent = current;
            currentFrostShader = new BitmapShader(current, Shader.TileMode.CLAMP, Shader.TileMode.CLAMP);
        }
        if (incoming != frostedIncoming) {
            frostedIncoming = incoming;
            incomingFrostShader = incoming == null ? null
                    : new BitmapShader(incoming, Shader.TileMode.CLAMP, Shader.TileMode.CLAMP);
        }
        if (parent.isAttachedToWindow()) {
            wallpaperRoot.getLocationOnScreen(rootLocation);
            parent.getLocationOnScreen(parentLocation);
        } else {
            // A detached preview has no screen coordinates. Accumulate the grid offset within Home.
            parentLocation[0] = parentLocation[1] = 0;
            for (View v = parent; v != wallpaperRoot && v.getParent() instanceof View; v = (View) v.getParent()) {
                parentLocation[0] += v.getLeft();
                parentLocation[1] += v.getTop();
            }
        }
        float rootLeft = rootLocation[0] - parentLocation[0] - rect.left;
        float rootTop = rootLocation[1] - parentLocation[1] - rect.top;
        updateFrostMatrix(currentFrostShader, current, rootLeft, rootTop);
        if (incomingFrostShader != null) updateFrostMatrix(incomingFrostShader, incoming, rootLeft, rootTop);
        return currentFrostShader != null;
    }

    /** Maps the wallpaper's low-resolution copy to the same full root that the visible CENTER_CROP image covers. */
    private void updateFrostMatrix(BitmapShader shader, Bitmap bitmap, float rootLeft, float rootTop) {
        float scale = Math.max(wallpaperRoot.getWidth() / (float) bitmap.getWidth(),
                wallpaperRoot.getHeight() / (float) bitmap.getHeight());
        float drawnWidth = bitmap.getWidth() * scale;
        float drawnHeight = bitmap.getHeight() * scale;
        float left = rootLeft + (wallpaperRoot.getWidth() - drawnWidth) * .5f;
        float top = rootTop + (wallpaperRoot.getHeight() - drawnHeight) * .5f;
        frostMatrix.reset();
        frostMatrix.setScale(scale, scale);
        frostMatrix.postTranslate(left, top);
        shader.setLocalMatrix(frostMatrix);
    }

    private void drawFrostedGlass(Canvas canvas, float radius) {
        float progress = Math.max(0f, Math.min(1f, frostSource.frostedProgress()));
        frost.setShader(currentFrostShader);
        // Keep the old low-resolution image opaque, then source-over the incoming one. Fading both at once reveals
        // the sharp wallpaper between them halfway through the transition.
        frost.setAlpha(255);
        canvas.drawRoundRect(localRect, radius, radius, frost);
        if (incomingFrostShader != null && progress > 0f) {
            frost.setShader(incomingFrostShader);
            frost.setAlpha(Math.round(progress * 255));
            canvas.drawRoundRect(localRect, radius, radius, frost);
        }
        frost.setAlpha(255);
        frost.setShader(null);
        canvas.drawRoundRect(localRect, radius, radius, glassMaterial);
        canvas.drawRoundRect(localRect, radius, radius, glassTint);
        canvas.drawRoundRect(localRect, radius, radius, glassReflection);
        canvas.drawRoundRect(localRect, radius, radius, glassShade);
        canvas.drawRoundRect(localRect, radius, radius, glassEdge);
    }

    private void clearFrostShaders() {
        frostedCurrent = null;
        frostedIncoming = null;
        currentFrostShader = null;
        incomingFrostShader = null;
    }
}
