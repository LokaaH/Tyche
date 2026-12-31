package dev.lokaa.tyche.gametest;

import com.google.gson.JsonArray;
import com.google.gson.JsonObject;
import com.google.gson.JsonParser;
import com.sun.net.httpserver.HttpExchange;
import com.sun.net.httpserver.HttpServer;

import java.io.IOException;
import java.io.InputStream;
import java.io.InputStreamReader;
import java.net.InetAddress;
import java.net.InetSocketAddress;
import java.net.URI;
import java.net.URLDecoder;
import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;
import java.nio.charset.StandardCharsets;
import java.util.Set;
import java.util.concurrent.ConcurrentSkipListSet;
import java.util.concurrent.Executors;

/**
 * Answers in place of Coflnet during the client tests, with the auction prices in tyche-stored-prices.json. Coflnet shuts out an address
 * that asks for too much, and a test asks for every floor's drops. The Bazaar's prices and the mayor still come from Hypixel.
 * Started with -PlivePrices, a test asks Coflnet itself.
 */
public final class StoredPrices {

    private static final String COFLNET = "https://sky.coflnet.com/api";
    private static final boolean LIVE = Boolean.getBoolean("tyche.livePrices");
    /** What the tests asked for that the file doesn't have. */
    private static final Set<String> MISSING = new ConcurrentSkipListSet<>();

    private static String address;
    private static JsonObject prices, bazaar;

    private StoredPrices() {}

    /** Where to ask instead of at this address. Only Coflnet's changes. */
    public static String inPlaceOf(String url) {
        return LIVE || !url.startsWith(COFLNET) ? url : address() + url.substring(COFLNET.length());
    }

    /** Fails when a price was missing, which would otherwise only show as an item that nobody sells. */
    public static void expectAll() {
        if (!MISSING.isEmpty()) throw new AssertionError("Add these to tyche-stored-prices.json: " + MISSING);
    }

    private static synchronized String address() {
        if (address != null) return address;
        try (InputStream in = StoredPrices.class.getResourceAsStream("/tyche-stored-prices.json")) {
            prices = JsonParser.parseReader(new InputStreamReader(in, StandardCharsets.UTF_8)).getAsJsonObject();
            HttpServer server = HttpServer.create(new InetSocketAddress(InetAddress.getLoopbackAddress(), 0), 0);
            server.setExecutor(Executors.newCachedThreadPool(Thread.ofPlatform().daemon().factory()));
            server.createContext("/", StoredPrices::answer);
            server.start();
            return address = "http://127.0.0.1:" + server.getAddress().getPort();
        } catch (IOException e) {
            throw new AssertionError("No stored prices", e);
        }
    }

    private static void answer(HttpExchange exchange) throws IOException {
        try (exchange) {
            String[] path = exchange.getRequestURI().getRawPath().split("/");
            String query = exchange.getRequestURI().getRawQuery();
            String answer = null;
            try {
                answer = switch (path[1]) {
                    case "auctions" -> listings(price(path[3], query), query); // /auctions/tag/{tag}/active/bin
                    case "bazaar" -> week(URLDecoder.decode(path[2], StandardCharsets.UTF_8)); // /bazaar/{tag}/history/week
                    case "item" -> sold(price(path[3], query), path[4].equals("history")); // /item/price/{tag}/analysis, or history/month
                    default -> null;
                };
            } catch (Exception e) {
                MISSING.add(exchange.getRequestURI() + " (" + e + ")");
            }
            byte[] body = answer == null ? new byte[0] : answer.getBytes(StandardCharsets.UTF_8);
            exchange.sendResponseHeaders(answer == null ? 500 : 200, body.length == 0 ? -1 : body.length);
            exchange.getResponseBody().write(body);
        }
    }

    /** The mod knows the Epic Spirit Pet by a name of its own, and Coflnet by its rarity. */
    private static double price(String id, String query) {
        String tag = URLDecoder.decode(id, StandardCharsets.UTF_8);
        if (tag.equals("PET_SPIRIT") && "EPIC".equals(rarity(query))) tag = "PET_SPIRIT_EPIC";
        if (prices.has(tag)) return prices.get(tag).getAsDouble();
        MISSING.add(tag);
        return 0;
    }

    private static String rarity(String query) {
        if (query != null) for (String part : query.split("&")) if (part.startsWith("Rarity=")) return part.substring(7);
        return null;
    }

    /** A few auctions close to each other, as the mod leaves out a single one far below the rest. */
    private static String listings(double price, String query) {
        JsonArray all = new JsonArray();
        for (double times : price > 0 ? new double[]{1, 1.02, 1.05, 1.1} : new double[0]) {
            JsonObject auction = new JsonObject();
            auction.addProperty("startingBid", price * times);
            auction.addProperty("tier", rarity(query) == null ? "EPIC" : rarity(query));
            all.add(auction);
        }
        return all.toString();
    }

    private static String sold(double price, boolean month) {
        JsonObject o = new JsonObject();
        if (!month) {
            o.addProperty("medianPrice", price);
            o.addProperty("totalSales", price > 0 ? 200 : 0);
            return o.toString();
        }
        o.addProperty("avg", price);
        o.addProperty("volume", 200);
        JsonArray points = new JsonArray();
        points.add(o);
        return points.toString();
    }

    /** The Bazaar's prices of today as those of the whole week, so that they fit the live ones the mod gets from Hypixel. */
    private static synchronized String week(String tag) throws Exception {
        if (bazaar == null) {
            try (HttpClient http = HttpClient.newHttpClient()) {
                bazaar = JsonParser.parseString(http.send(HttpRequest.newBuilder(URI.create("https://api.hypixel.net/v2/skyblock/bazaar")).build(),
                        HttpResponse.BodyHandlers.ofString()).body()).getAsJsonObject().getAsJsonObject("products");
            }
        }
        JsonObject now = bazaar.getAsJsonObject(tag).getAsJsonObject("quick_status"), point = new JsonObject();
        point.add("buy", now.get("buyPrice"));
        point.add("sell", now.get("sellPrice"));
        JsonArray points = new JsonArray();
        points.add(point);
        return points.toString();
    }
}
