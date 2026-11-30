package com.urlcustomdiscs.api.download;

import com.urlcustomdiscs.api.http.ApiException;

import java.io.IOException;
import java.io.InputStream;
import java.io.OutputStream;
import java.net.Inet4Address;
import java.net.Inet6Address;
import java.net.InetAddress;
import java.net.URI;
import java.net.UnknownHostException;
import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;
import java.nio.file.Files;
import java.nio.file.Path;
import java.time.Duration;
import java.util.Locale;
import java.util.Map;

/**
 * Downloads a direct audio link sent by a plugin, without letting it reach anything private.
 *
 * <p>The link comes from an anonymous user, so before each request (and each redirect) the host is
 * resolved and refused if any of its addresses is local, private or reserved: otherwise a link like
 * http://127.0.0.1:... or http://169.254.169.254/ (cloud metadata) would make the API read its own network.
 * The size is checked while downloading, not trusted from the headers.
 *
 * <p>Known limit: the HTTP client resolves the host again when it connects, so a DNS server answering
 * differently a second later (DNS rebinding) could still slip through. Running the API on a machine whose
 * private network holds nothing sensitive, as on a typical VPS, keeps that harmless.
 */
public final class SafeDownloader {

    private static final int MAX_REDIRECTS = 5;
    private static final String USER_AGENT = "URLCustomDiscsAPI/3";

    private final HttpClient client = HttpClient.newBuilder()
            .followRedirects(HttpClient.Redirect.NEVER)
            .connectTimeout(Duration.ofSeconds(10))
            .build();
    private final Duration timeout;

    public SafeDownloader(Duration timeout) {
        this.timeout = timeout;
    }

    /** Downloads {@code url} into {@code target}, at most {@code maxBytes}. */
    public void download(String url, Path target, long maxBytes) throws ApiException {
        URI uri = parse(ShareLinks.toDirect(url));
        long deadline = System.nanoTime() + timeout.toNanos();
        for (int redirects = 0; ; redirects++) {
            checkAllowed(uri);
            HttpResponse<InputStream> response = send(uri, deadline);
            int status = response.statusCode();
            if (status >= 300 && status < 400 && response.headers().firstValue("Location").isPresent()) {
                closeQuietly(response.body());
                if (redirects >= MAX_REDIRECTS) {
                    throw downloadFailed("too many redirects");
                }
                uri = parse(uri.resolve(response.headers().firstValue("Location").get()).toString());
                continue;
            }
            try (InputStream body = response.body()) {
                if (status / 100 != 2) {
                    throw downloadFailed("the site answered HTTP " + status);
                }
                // A share link or a site page instead of the file: FFmpeg would only say it cannot read it.
                String type = response.headers().firstValue("Content-Type").orElse("").toLowerCase(Locale.ROOT);
                if (type.startsWith("text/html")) {
                    throw new ApiException(422, "NOT_AUDIO_LINK", "This link opens a web page, not an audio file.");
                }
                long announced = response.headers().firstValueAsLong("Content-Length").orElse(-1);
                if (announced > maxBytes) {
                    throw tooLarge(maxBytes);
                }
                copyLimited(body, target, maxBytes, deadline);
                return;
            } catch (IOException e) {
                throw downloadFailed(e.getMessage());
            }
        }
    }

    private HttpResponse<InputStream> send(URI uri, long deadline) throws ApiException {
        Duration left = Duration.ofNanos(deadline - System.nanoTime());
        if (left.isNegative() || left.isZero()) {
            throw downloadFailed("timed out");
        }
        HttpRequest request = HttpRequest.newBuilder(uri)
                .timeout(left)
                .header("User-Agent", USER_AGENT)
                .GET()
                .build();
        try {
            return client.send(request, HttpResponse.BodyHandlers.ofInputStream());
        } catch (IOException e) {
            throw downloadFailed(e.getMessage() == null ? e.getClass().getSimpleName() : e.getMessage());
        } catch (InterruptedException e) {
            Thread.currentThread().interrupt();
            throw downloadFailed("interrupted");
        }
    }

    private static void copyLimited(InputStream in, Path target, long maxBytes, long deadline) throws IOException, ApiException {
        byte[] buffer = new byte[64 * 1024];
        long total = 0;
        try (OutputStream out = Files.newOutputStream(target)) {
            int read;
            while ((read = in.read(buffer)) != -1) {
                total += read;
                if (total > maxBytes) {
                    throw tooLarge(maxBytes);
                }
                if (System.nanoTime() > deadline) {
                    throw downloadFailed("timed out");
                }
                out.write(buffer, 0, read);
            }
        }
        if (total == 0) {
            throw downloadFailed("the file is empty");
        }
    }

    private static URI parse(String url) throws ApiException {
        URI uri;
        try {
            uri = new URI(url.strip());
        } catch (Exception e) {
            throw notAllowed("this is not a valid link");
        }
        String scheme = uri.getScheme() == null ? "" : uri.getScheme().toLowerCase(Locale.ROOT);
        if (!scheme.equals("http") && !scheme.equals("https")) {
            throw notAllowed("only http and https links are accepted");
        }
        if (uri.getHost() == null || uri.getHost().isBlank()) {
            throw notAllowed("the link has no host");
        }
        if (uri.getUserInfo() != null) {
            throw notAllowed("links with a user name or password are not accepted");
        }
        return uri;
    }

    /** Refuses a host if any of its addresses is not a public one. */
    static void checkAllowed(URI uri) throws ApiException {
        InetAddress[] addresses;
        try {
            addresses = InetAddress.getAllByName(uri.getHost());
        } catch (UnknownHostException e) {
            throw downloadFailed("unknown host " + uri.getHost());
        }
        for (InetAddress address : addresses) {
            if (!isPublic(address)) {
                throw notAllowed("this address is not reachable from the API");
            }
        }
    }

    static boolean isPublic(InetAddress address) {
        if (address.isAnyLocalAddress() || address.isLoopbackAddress() || address.isLinkLocalAddress()
                || address.isSiteLocalAddress() || address.isMulticastAddress()) {
            return false;
        }
        byte[] bytes = address.getAddress();
        if (address instanceof Inet4Address) {
            int first = bytes[0] & 0xFF;
            int second = bytes[1] & 0xFF;
            return first != 0                                   // 0.0.0.0/8 "this network"
                    && !(first == 100 && second >= 64 && second <= 127) // 100.64.0.0/10 carrier-grade NAT
                    && !(first == 192 && second == 0 && (bytes[2] & 0xFF) == 0) // 192.0.0.0/24 protocol assignments
                    && !(first == 198 && (second == 18 || second == 19))       // 198.18.0.0/15 benchmarking
                    && first < 240;                              // 240.0.0.0/4 reserved, broadcast
        }
        if (address instanceof Inet6Address) {
            int first = bytes[0] & 0xFF;
            if ((first & 0xFE) == 0xFC) {                        // fc00::/7 unique local
                return false;
            }
            // ::ffff:a.b.c.d (IPv4-mapped) and 64:ff9b::a.b.c.d (NAT64): judge the IPv4 inside.
            boolean mapped = isZero(bytes, 0, 10) && (bytes[10] & 0xFF) == 0xFF && (bytes[11] & 0xFF) == 0xFF;
            boolean nat64 = (bytes[0] & 0xFF) == 0x00 && (bytes[1] & 0xFF) == 0x64 && (bytes[2] & 0xFF) == 0xFF
                    && (bytes[3] & 0xFF) == 0x9B && isZero(bytes, 4, 12);
            if (mapped || nat64) {
                try {
                    return isPublic(InetAddress.getByAddress(new byte[]{bytes[12], bytes[13], bytes[14], bytes[15]}));
                } catch (UnknownHostException e) {
                    return false;
                }
            }
        }
        return true;
    }

    private static boolean isZero(byte[] bytes, int from, int to) {
        for (int i = from; i < to; i++) {
            if (bytes[i] != 0) {
                return false;
            }
        }
        return true;
    }

    private static void closeQuietly(InputStream in) {
        try {
            in.close();
        } catch (IOException ignored) {
            // nothing to do
        }
    }

    private static ApiException notAllowed(String reason) {
        return new ApiException(400, "URL_NOT_ALLOWED", "Link refused: " + reason + ".");
    }

    private static ApiException downloadFailed(String reason) {
        return new ApiException(422, "DOWNLOAD_FAILED", "Could not download the audio: " + reason + ".");
    }

    private static ApiException tooLarge(long maxBytes) {
        return new ApiException(413, "AUDIO_TOO_LARGE", "The audio file is larger than "
                + (maxBytes / (1024 * 1024)) + " MB.", Map.of("maxMegabytes", maxBytes / (1024 * 1024)));
    }
}
