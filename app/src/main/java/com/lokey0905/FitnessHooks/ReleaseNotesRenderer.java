package com.lokey0905.FitnessHooks;

import android.content.ActivityNotFoundException;
import android.content.Context;
import android.content.Intent;
import android.net.Uri;
import android.text.Spanned;
import android.text.method.LinkMovementMethod;
import android.widget.TextView;

import androidx.annotation.NonNull;

import io.noties.markwon.AbstractMarkwonPlugin;
import io.noties.markwon.Markwon;
import io.noties.markwon.MarkwonConfiguration;

/** Native text rendering only: no WebView, HTML plugin, image loading, or network requests. */
final class ReleaseNotesRenderer {
    static Spanned render(Context context, String markdown) {
        return renderer(context).toMarkdown(markdown);
    }

    /** Call after the dialog creates its message view so list markers use its actual text metrics. */
    static void bind(TextView messageView) {
        if (messageView == null) return;
        CharSequence text = messageView.getText();
        if (text instanceof Spanned) {
            renderer(messageView.getContext()).setParsedMarkdown(messageView, (Spanned) text);
            messageView.setMovementMethod(LinkMovementMethod.getInstance());
        }
    }

    private static Markwon renderer(Context context) {
        // Core renders headings, emphasis, lists, code, and links. Without an image plugin,
        // Markdown images retain their alternative text and never fetch remote resources.
        return Markwon.builder(context)
                .usePlugin(new AbstractMarkwonPlugin() {
                    @Override
                    public void configureConfiguration(@NonNull MarkwonConfiguration.Builder builder) {
                        builder.linkResolver((view, link) -> {
                            Uri destination = Uri.parse(link);
                            String scheme = destination.getScheme();
                            if (!("https".equalsIgnoreCase(scheme) || "http".equalsIgnoreCase(scheme))
                                    || destination.getHost() == null || destination.getHost().isEmpty()) {
                                return;
                            }
                            try {
                                view.getContext().startActivity(new Intent(Intent.ACTION_VIEW, destination)
                                        .addCategory(Intent.CATEGORY_BROWSABLE)
                                        .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK));
                            } catch (ActivityNotFoundException | SecurityException ignored) {
                                // A missing or restricted browser must not close the update dialog.
                            }
                        });
                    }
                })
                .build();
    }

    private ReleaseNotesRenderer() {}
}
