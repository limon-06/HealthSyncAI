package com.healthsync.ai.external;

import com.healthsync.ai.model.FoodItem;
import com.healthsync.ai.util.Json;

import java.io.IOException;
import java.net.URI;
import java.net.URLEncoder;
import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;
import java.nio.charset.StandardCharsets;
import java.time.Duration;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/**
 * Searches the Open Food Facts API and turns the results into FoodItem objects (calories and macros per serving).
 * Docs: https://openfoodfacts.github.io/openfoodfacts-server/api/
 * Text search uses Search-a-licious; if that fails we fall back to the older /cgi/search.pl endpoint.
 */
public class OpenFoodFactsClient {
    private static final String USER_AGENT = "HealthSyncAI/1.0 (healthsync-ai@example.com)";
    private static final int PAGE_SIZE = 20;
    private static final String FIELDS = "code,product_name,brands,image_front_small_url,image_small_url,"
            + "image_front_url,image_url,serving_size,serving_quantity,nutriments";
    private static final Pattern SERVING_REGEX = Pattern.compile("(\\d+(?:[.,]\\d+)?)\\s*(?:g|ml)", Pattern.CASE_INSENSITIVE);

    private final HttpClient http = HttpClient.newBuilder().connectTimeout(Duration.ofSeconds(8)).build();

    /** Thrown when Open Food Facts says "too many requests". */
    public static class RateLimitedException extends IOException {
        public RateLimitedException() {
            super("Open Food Facts is busy right now. Please wait a minute and try again.");
        }
    }

    public List<FoodItem> search(String rawQuery) throws IOException {
        String query = sanitize(rawQuery);
        if (query.isEmpty()) return new ArrayList<>();
        try {
            return parse(get("https://search.openfoodfacts.org/search?q=" + enc(query)
                    + "&page_size=" + PAGE_SIZE + "&fields=" + enc(FIELDS)));
        } catch (RateLimitedException e) {
            throw e;
        } catch (Exception first) {
            try {
                return parse(get("https://world.openfoodfacts.org/cgi/search.pl?search_terms=" + enc(query)
                        + "&search_simple=1&action=process&json=1&page_size=" + PAGE_SIZE + "&fields=" + enc(FIELDS)));
            } catch (IllegalArgumentException bad) {
                throw new IOException("Bad response from Open Food Facts", bad);
            }
        }
    }

    // Search-a-licious uses Lucene syntax, so strip characters that have special meaning
    private static String sanitize(String raw) {
        if (raw == null) return "";
        return raw.replaceAll("[+\\-!(){}\\[\\]^\"~*?:\\\\/&|]", " ").replaceAll("\\s+", " ").trim();
    }

    private static String enc(String s) {
        return URLEncoder.encode(s, StandardCharsets.UTF_8);
    }

    private String get(String url) throws IOException {
        try {
            HttpRequest req = HttpRequest.newBuilder(URI.create(url)).timeout(Duration.ofSeconds(15))
                    .header("User-Agent", USER_AGENT).header("Accept", "application/json").GET().build();
            HttpResponse<String> res = http.send(req, HttpResponse.BodyHandlers.ofString());
            if (res.statusCode() == 429) throw new RateLimitedException();
            if (res.statusCode() != 200) throw new IOException("HTTP " + res.statusCode());
            return res.body();
        } catch (InterruptedException e) {
            Thread.currentThread().interrupt();
            throw new IOException("Search was interrupted", e);
        }
    }

    // Search-a-licious returns {"hits":[...]}, the legacy endpoint returns {"products":[...]}
    private static List<FoodItem> parse(String text) {
        Map<?, ?> root = Json.asMap(Json.parse(text));
        List<FoodItem> foods = new ArrayList<>();
        if (root == null) return foods;
        List<?> products = Json.asList(root.get("hits"));
        if (products == null) products = Json.asList(root.get("products"));
        if (products == null) return foods;
        for (Object p : products) {
            FoodItem item = parseProduct(p);
            if (item != null) foods.add(item);
        }
        return foods;
    }

    private static FoodItem parseProduct(Object product) {
        String name = Json.str(product, "product_name").trim();
        if (name.isEmpty() || name.equals("null")) return null;
        Map<?, ?> nutriments = Json.asMap(Json.asMap(product).get("nutriments"));
        if (nutriments == null) return null;          // no calorie data: can't be tracked

        Double kcal100 = Json.num(nutriments, "energy-kcal_100g", "energy-kcal");
        if (kcal100 == null) {
            Double kj = Json.num(nutriments, "energy_100g");   // energy_100g is in kJ
            if (kj == null) return null;
            kcal100 = kj / 4.184;
        }
        double carbs100 = orZero(Json.num(nutriments, "carbohydrates_100g"));
        double protein100 = orZero(Json.num(nutriments, "proteins_100g"));
        double fat100 = orZero(Json.num(nutriments, "fat_100g"));

        // "1 serving" = the product's serving size if it has one, otherwise 100 g
        String servingText = Json.str(product, "serving_size").trim();
        if (servingText.isEmpty() || servingText.equals("null")) servingText = null;
        Double servingGrams = null;
        Double quantity = Json.num(product, "serving_quantity");
        if (quantity != null && quantity > 0) {
            servingGrams = quantity;
        } else if (servingText != null) {
            Matcher m = SERVING_REGEX.matcher(servingText);
            if (m.find()) {
                try {
                    double g = Double.parseDouble(m.group(1).replace(',', '.'));
                    if (g > 0) servingGrams = g;
                } catch (NumberFormatException ignored) { }
            }
        }
        double grams = servingGrams != null ? servingGrams : 100.0;
        String label = servingGrams == null ? "100 g" : (servingText != null ? servingText : trim(grams) + " g");
        double factor = grams / 100.0;

        String brand = "";
        Object brandValue = Json.asMap(product).get("brands");
        if (brandValue instanceof List<?> l && !l.isEmpty()) brand = String.valueOf(l.get(0));
        else if (brandValue instanceof String s) brand = s.split(",")[0];

        return new FoodItem(Json.str(product, "code"), name, brand.trim(), findImage(product), label,
                kcal100 * factor, carbs100 * factor, protein100 * factor, fat100 * factor, "off", "");
    }

    private static String findImage(Object product) {
        for (String key : new String[]{"image_front_small_url", "image_small_url", "image_front_thumb_url",
                "image_front_url", "image_url"}) {
            String url = Json.str(product, key);
            if (url.startsWith("http")) return url.replace("http://", "https://");
        }
        return "";
    }

    private static double orZero(Double d) { return d == null ? 0.0 : d; }

    private static String trim(double v) {
        return v == Math.floor(v) ? String.valueOf((long) v) : String.format(java.util.Locale.US, "%.1f", v);
    }
}
