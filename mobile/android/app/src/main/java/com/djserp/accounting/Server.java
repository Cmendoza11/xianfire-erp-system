package com.djserp.accounting;

import android.content.Context;
import android.content.SharedPreferences;
import android.net.Uri;

/** The saved server address, e.g. https://accounting.example.com. */
final class Server {
    private static final String PREFS = "server";
    private static final String KEY_URL = "url";

    private Server() {}

    /** The address chosen under "Change server", else the one built into the app (SERVER_URL in app/build.gradle). */
    static String get(Context context) {
        String saved = prefs(context).getString(KEY_URL, "");
        return saved.isEmpty() ? normalize(BuildConfig.SERVER_URL) : saved;
    }

    static void save(Context context, String url) {
        prefs(context).edit().putString(KEY_URL, url).apply();
    }

    /** Adds https:// when the scheme is missing and drops trailing slashes; returns "" when not a web address. */
    static String normalize(String input) {
        String url = input == null ? "" : input.trim();
        if (url.isEmpty()) return "";
        if (!url.matches("(?i)^https?://.*")) url = "https://" + url;
        while (url.endsWith("/")) url = url.substring(0, url.length() - 1);
        Uri uri = Uri.parse(url);
        return uri.getHost() == null || uri.getHost().isEmpty() ? "" : url;
    }

    /** True when the link belongs to the saved server, so it opens inside the app. */
    static boolean owns(Context context, Uri link) {
        Uri server = Uri.parse(get(context));
        return link.getHost() != null && link.getHost().equalsIgnoreCase(server.getHost())
                && link.getPort() == server.getPort();
    }

    private static SharedPreferences prefs(Context context) {
        return context.getSharedPreferences(PREFS, Context.MODE_PRIVATE);
    }
}
