package com.lokey0905.FitnessHooks;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertNull;
import static org.junit.Assert.assertTrue;

import android.content.ActivityNotFoundException;
import android.content.Context;
import android.content.ContextWrapper;
import android.content.Intent;
import android.text.Spanned;
import android.text.method.LinkMovementMethod;
import android.text.style.ClickableSpan;
import android.text.style.DynamicDrawableSpan;
import android.util.TypedValue;
import android.widget.TextView;

import org.junit.Test;
import org.junit.runner.RunWith;
import org.robolectric.RobolectricTestRunner;
import org.robolectric.RuntimeEnvironment;
import org.robolectric.annotation.Config;

import io.noties.markwon.core.spans.BulletListItemSpan;
import io.noties.markwon.core.spans.CodeSpan;
import io.noties.markwon.core.spans.HeadingSpan;
import io.noties.markwon.core.spans.OrderedListItemSpan;
import io.noties.markwon.core.spans.StrongEmphasisSpan;

@RunWith(RobolectricTestRunner.class)
@Config(sdk = 28)
public final class ReleaseNotesRendererTest {
    @Test
    @Config(sdk = {28, 34})
    public void markdownUsesNativeFormattingInsteadOfShowingItsDelimiters() {
        Spanned notes = ReleaseNotesRenderer.render(context(),
                "## Updates\n\n- **Fixed** `steps`\n- [Details](https://example.com/release)");
        assertTrue(notes.toString().contains("Updates"));
        assertTrue(notes.toString().contains("Fixed"));
        assertTrue(notes.toString().contains("steps"));
        assertTrue(notes.toString().contains("Details"));
        assertFalse(notes.toString().contains("##"));
        assertFalse(notes.toString().contains("**"));
        assertFalse(notes.toString().contains("`"));
        assertFalse(notes.toString().contains("[Details]"));
        assertEquals(1, spans(notes, HeadingSpan.class).length);
        assertEquals(1, spans(notes, StrongEmphasisSpan.class).length);
        assertEquals(1, spans(notes, CodeSpan.class).length);
        assertEquals(2, spans(notes, BulletListItemSpan.class).length);
        assertEquals(1, spans(notes, ClickableSpan.class).length);
    }

    @Test
    public void bindingMeasuresLongListMarkersAndEnablesLinksOnTheActualTextView() {
        TextView message = new TextView(context());
        message.setTextSize(TypedValue.COMPLEX_UNIT_PX, 48);
        message.setText(ReleaseNotesRenderer.render(context(),
                "123456789. [Details](https://example.com/release)"));
        ReleaseNotesRenderer.bind(message);
        Spanned notes = (Spanned) message.getText();
        OrderedListItemSpan[] markers = spans(notes, OrderedListItemSpan.class);
        assertEquals(1, markers.length);
        assertTrue(markers[0].getLeadingMargin(true)
                >= Math.round(message.getPaint().measureText("123456789.\u00a0")));
        assertTrue(message.getMovementMethod() instanceof LinkMovementMethod);
        assertEquals(1, spans(notes, ClickableSpan.class).length);
    }

    @Test
    public void imageMarkdownShowsItsAlternativeTextWithoutDrawableOrClickSpans() {
        RecordingContext context = new RecordingContext(context());
        Spanned notes = ReleaseNotesRenderer.render(context,
                "![Release screenshot](https://example.com/screenshot.png)\n\nPlain text.");
        assertTrue(notes.toString().contains("Release screenshot"));
        assertTrue(notes.toString().contains("Plain text."));
        assertFalse(notes.toString().contains("https://example.com/screenshot.png"));
        assertEquals(0, spans(notes, DynamicDrawableSpan.class).length);
        assertEquals(0, spans(notes, ClickableSpan.class).length);
        assertEquals(0, context.opens);
    }

    @Test
    public void validWebLinksOpenOnlyAfterTheUserClicks() {
        for (String url : new String[]{"https://example.com/release", "http://example.com/help"}) {
            RecordingContext context = new RecordingContext(context());
            Spanned notes = ReleaseNotesRenderer.render(context, "[Details](" + url + ")");
            assertEquals(0, context.opens);
            assertNull(context.lastIntent);
            spans(notes, ClickableSpan.class)[0].onClick(new TextView(context));
            assertEquals(1, context.opens);
            assertEquals(Intent.ACTION_VIEW, context.lastIntent.getAction());
            assertEquals(url, context.lastIntent.getDataString());
            assertTrue(context.lastIntent.hasCategory(Intent.CATEGORY_BROWSABLE));
        }
    }

    @Test
    public void localCustomAndMalformedDestinationsNeverStartAnActivity() {
        for (String url : new String[]{"file:///sdcard/example", "content://example/item",
                "intent://example/#Intent;scheme=other;end", "javascript:alert(1)",
                "data:text/plain,example", "mailto:example@example.com", "/relative/path", "https:"}) {
            RecordingContext context = new RecordingContext(context());
            Spanned notes = ReleaseNotesRenderer.render(context, "[Details](<" + url + ">)");
            assertEquals(1, spans(notes, ClickableSpan.class).length);
            spans(notes, ClickableSpan.class)[0].onClick(new TextView(context));
            assertEquals(url, 0, context.opens);
            assertNull(context.lastIntent);
        }
    }

    @Test
    public void missingOrRestrictedBrowserDoesNotCrashTheMessage() {
        for (RuntimeException failure : new RuntimeException[]{
                new ActivityNotFoundException("No browser"), new SecurityException("Restricted")}) {
            RecordingContext context = new RecordingContext(context());
            context.failure = failure;
            Spanned notes = ReleaseNotesRenderer.render(context, "[Details](https://example.com/release)");
            spans(notes, ClickableSpan.class)[0].onClick(new TextView(context));
            assertEquals(1, context.opens);
        }
    }

    private static Context context() {
        return RuntimeEnvironment.getApplication();
    }

    private static <T> T[] spans(Spanned text, Class<T> type) {
        return text.getSpans(0, text.length(), type);
    }

    private static final class RecordingContext extends ContextWrapper {
        int opens;
        Intent lastIntent;
        RuntimeException failure;

        RecordingContext(Context base) { super(base); }

        @Override public void startActivity(Intent intent) {
            opens++;
            if (failure != null) throw failure;
            lastIntent = intent;
        }
    }
}
