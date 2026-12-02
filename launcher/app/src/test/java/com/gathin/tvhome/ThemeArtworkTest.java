package com.gathin.tvhome;

import android.graphics.PixelFormat;

import org.junit.Test;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertTrue;

public class ThemeArtworkTest {
    @Test public void aFullBleedCardIsOpaqueSoTheTileBackgroundUnderItIsDropped() {
        // An opaque, non-fit pack banner (the Odyssey WebPs) reports OPAQUE, as the bundled WebPs did before it.
        assertEquals(PixelFormat.OPAQUE, ThemeArtwork.opacity(false, 255));
    }

    @Test public void aFittedOrFadedCardStaysTranslucent() {
        // A fitted sprite shows the card ground around it, and a faded card shows what is behind it.
        assertEquals(PixelFormat.TRANSLUCENT, ThemeArtwork.opacity(true, 255));
        assertEquals(PixelFormat.TRANSLUCENT, ThemeArtwork.opacity(false, 254));
        assertEquals(PixelFormat.TRANSLUCENT, ThemeArtwork.opacity(true, 0));
    }

    @Test public void glassModeAcceptsOnlyACompleteTransparentBanner() {
        ThemeArtReference.Value complete = ThemeArtReference.parse("banners/character.webp");
        ThemeArtReference.Value atlas = ThemeArtReference.parse("banners/atlas.webp#0");
        ThemeArtReference.Value region = ThemeArtReference.parse("banners/character.webp#0,0,200,100");
        assertTrue(ThemeArtwork.glassSource(complete, true, true));
        assertFalse(ThemeArtwork.glassSource(complete, true, false));
        assertFalse(ThemeArtwork.glassSource(complete, false, true));
        assertFalse(ThemeArtwork.glassSource(atlas, true, true));
        assertFalse(ThemeArtwork.glassSource(region, true, true));
    }
}
