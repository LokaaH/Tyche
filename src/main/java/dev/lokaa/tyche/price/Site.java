package dev.lokaa.tyche.price;

import com.google.gson.JsonElement;
import com.google.gson.JsonObject;
import com.google.gson.JsonParser;

import java.io.ByteArrayInputStream;
import java.io.IOException;
import java.io.InputStream;
import java.io.InputStreamReader;
import java.io.Reader;
import java.net.URI;
import java.net.URLEncoder;
import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;
import java.net.http.HttpTimeoutException;
import java.nio.charset.StandardCharsets;
import java.time.Duration;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.ExecutionException;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.TimeoutException;
import java.util.zip.GZIPInputStream;

/** Read-only GET requests to the price sites. */
final class Site {

    private static final Duration TIMEOUT = Duration.ofSeconds(8);
    /** How long to hold back after a site refused a request without saying how long. */
    private static final long REFUSED_MS = 5_000;

    private final Duration timeout;
    private final HttpClient http;

    Site() {
        this(TIMEOUT);
    }

    /** @param timeout how long an answer can take, from connecting to its last byte */
    Site(Duration timeout) {
        this.timeout = timeout;
        http = HttpClient.newBuilder().connectTimeout(timeout).followRedirects(HttpClient.Redirect.NORMAL).build();
    }

    /** A site's answer to more requests than it allows. */
    static final class TooManyRequests extends IllegalStateException {
        final long retryMs;

        private TooManyRequests(long retryMs) {
            super("HTTP 429");
            this.retryMs = retryMs;
        }
    }

    /** A site's answer to somebody it doesn't let in, which is HTTP 403. */
    static final class Forbidden extends IllegalStateException {
        private Forbidden() {
            super("HTTP 403");
        }
    }

    JsonElement json(String url) throws Exception {
        try (Reader body = get(url)) {
            return JsonParser.parseReader(body);
        }
    }

    Reader get(String url) throws Exception {
        HttpRequest req = HttpRequest.newBuilder(URI.create(url)).timeout(timeout)
                .header("Accept", "application/json")
                .header("Accept-Encoding", "gzip")
                .header("User-Agent", "Tyche-Fabric-Mod/1.0")
                .GET().build();
        HttpResponse<byte[]> res = send(req);
        if (res.statusCode() == 429) throw new TooManyRequests(retryAfter(res.headers().firstValue("Retry-After").orElse("")));
        if (res.statusCode() == 403) throw new Forbidden();
        if (res.statusCode() / 100 != 2) throw new IllegalStateException("HTTP " + res.statusCode());
        return body(res.body(), res.headers().firstValue("Content-Encoding").orElse(""));
    }

    /** Before Java 26 the request's own timeout ends with the headers, so an answer that stops halfway would hold its queue up for good. */
    private HttpResponse<byte[]> send(HttpRequest req) throws Exception {
        CompletableFuture<HttpResponse<byte[]>> answer = http.sendAsync(req, HttpResponse.BodyHandlers.ofByteArray());
        try {
            return answer.get(timeout.toMillis(), TimeUnit.MILLISECONDS);
        } catch (TimeoutException ex) {
            throw new HttpTimeoutException("no whole answer in " + timeout.toMillis() + " ms");
        } catch (ExecutionException ex) {
            throw ex.getCause() instanceof Exception cause ? cause : ex;
        } finally {
            answer.cancel(true); // does nothing to one that is done
        }
    }

    /** The text of a response. Java's client doesn't unpack gzip itself. */
    static Reader body(byte[] bytes, String encoding) throws IOException {
        InputStream in = new ByteArrayInputStream(bytes);
        if (encoding.equalsIgnoreCase("gzip")) in = new GZIPInputStream(in);
        return new InputStreamReader(in, StandardCharsets.UTF_8);
    }

    /** A header that asks for more than a day is a mistake. */
    private static final int LONGEST_S = 86_400;

    /** The wait a Retry-After header asks for in seconds, or a guess without a number there. */
    static long retryAfter(String header) {
        try {
            return Math.clamp(Long.parseLong(header.trim()), 1, LONGEST_S) * 1000L;
        } catch (NumberFormatException ex) {
            return REFUSED_MS;
        }
    }

    static String encode(String tag) {
        return URLEncoder.encode(tag, StandardCharsets.UTF_8);
    }

    static double num(JsonObject o, String key) {
        JsonElement e = o.get(key);
        if (e == null || e.isJsonNull()) return 0;
        try {
            return e.getAsDouble();
        } catch (Exception ex) {
            return 0;
        }
    }
}
