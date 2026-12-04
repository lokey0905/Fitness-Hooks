package com.lokey0905.FitnessHooks;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertTrue;

import android.content.Context;

import androidx.appcompat.view.ContextThemeWrapper;
import androidx.core.graphics.ColorUtils;

import com.google.android.material.card.MaterialCardView;
import com.google.android.material.color.MaterialColors;
import com.google.android.material.dialog.MaterialAlertDialogBuilder;
import com.google.android.material.shape.MaterialShapeDrawable;

import org.junit.Test;
import org.junit.runner.RunWith;
import org.robolectric.RobolectricTestRunner;
import org.robolectric.RuntimeEnvironment;
import org.robolectric.annotation.Config;

/** Resolve actual component styling without applying a wallpaper/dynamic-color overlay. */
@RunWith(RobolectricTestRunner.class)
@Config(sdk = {28, 30, 34})
public final class StaticThemeTest {
    @Test
    @Config(qualifiers = "notnight")
    public void lightCardsAndDialogsUseTheGreenSurfacePalette() {
        assertComponentColors(0xfff7fbf2, 0xffe0e4db, 0xffe5e9e1, 0xffc1c9be);
    }

    @Test
    @Config(qualifiers = "night")
    public void darkCardsAndDialogsUseTheGreenSurfacePalette() {
        assertComponentColors(0xff101510, 0xff313630, 0xff262b26, 0xff424941);
    }

    private void assertComponentColors(int surface, int highest, int high, int outlineVariant) {
        Context context = new ContextThemeWrapper(RuntimeEnvironment.getApplication(), R.style.Theme_FitnessHooks);
        MaterialCardView outlined = new MaterialCardView(context);
        MaterialCardView filled = new MaterialCardView(context, null,
                com.google.android.material.R.attr.materialCardViewFilledStyle);
        MaterialAlertDialogBuilder dialog = new MaterialAlertDialogBuilder(context);

        // Exercise the components that previously inherited purple baseline tokens.
        assertEquals(surface, outlined.getCardBackgroundColor().getDefaultColor());
        assertEquals(outlineVariant, outlined.getStrokeColorStateList().getDefaultColor());
        assertEquals(highest, filled.getCardBackgroundColor().getDefaultColor());
        assertTrue(dialog.getBackground() instanceof MaterialShapeDrawable);
        MaterialShapeDrawable dialogBackground = (MaterialShapeDrawable) dialog.getBackground();
        assertEquals(high, dialogBackground.getFillColor().getDefaultColor());

        int primary = color(context, androidx.appcompat.R.attr.colorPrimary);
        int onPrimary = color(context, com.google.android.material.R.attr.colorOnPrimary);
        int onSurface = color(context, com.google.android.material.R.attr.colorOnSurface);
        assertTrue("Primary button text contrast", ColorUtils.calculateContrast(onPrimary, primary) >= 4.5);
        assertTrue("Dialog text contrast", ColorUtils.calculateContrast(onSurface, high) >= 4.5);
    }

    private static int color(Context context, int attribute) {
        return MaterialColors.getColor(context, attribute, "StaticThemeTest");
    }
}
