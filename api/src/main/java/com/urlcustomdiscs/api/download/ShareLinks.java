package com.urlcustomdiscs.api.download;

import java.net.URI;
import java.util.Locale;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/**
 * Turns the "share" links of file hosts, which open a web page, into links to the file itself.
 * Anything else is returned unchanged.
 */
public final class ShareLinks {

    /** drive.google.com/file/d/&lt;id&gt;/view, /edit, /preview... */
    private static final Pattern DRIVE_FILE = Pattern.compile("^/file/d/([A-Za-z0-9_-]{10,})(/.*)?$");
    /** drive.google.com/open?id=&lt;id&gt; and /uc?id=&lt;id&gt; */
    private static final Pattern ID_PARAMETER = Pattern.compile("(?:^|&)id=([A-Za-z0-9_-]{10,})(?:&|$)");

    private ShareLinks() {
    }

    public static String toDirect(String url) {
        URI uri;
        try {
            uri = new URI(url.strip());
        } catch (Exception e) {
            return url; // refused later with a proper message
        }
        String host = uri.getHost() == null ? "" : uri.getHost().toLowerCase(Locale.ROOT);
        String path = uri.getPath() == null ? "" : uri.getPath();
        String query = uri.getRawQuery() == null ? "" : uri.getRawQuery();

        if (host.equals("drive.google.com")) {
            Matcher file = DRIVE_FILE.matcher(path);
            if (file.matches()) {
                return googleDrive(file.group(1));
            }
            Matcher id = ID_PARAMETER.matcher(query);
            if ((path.equals("/open") || path.equals("/uc")) && id.find()) {
                return googleDrive(id.group(1));
            }
        }
        if (host.equals("dropbox.com") || host.endsWith(".dropbox.com")) {
            // ?dl=0 shows a preview page, ?dl=1 sends the file.
            String direct = query.isEmpty() ? "dl=1"
                    : query.matches("(^|.*&)dl=\\d(&.*|$)") ? query.replaceAll("(^|&)dl=\\d", "$1dl=1") : query + "&dl=1";
            return uri.getScheme() + "://" + uri.getRawAuthority() + uri.getRawPath() + "?" + direct;
        }
        return url;
    }

    private static String googleDrive(String id) {
        return "https://drive.usercontent.google.com/download?id=" + id + "&export=download";
    }
}
