package local.deskclock;

import android.net.Uri;

import org.json.JSONArray;
import org.json.JSONException;
import org.json.JSONObject;

import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.io.InputStream;
import java.net.URL;
import java.nio.charset.StandardCharsets;
import java.time.Duration;
import java.time.Instant;
import java.time.LocalDate;
import java.time.ZoneId;
import java.time.ZonedDateTime;
import java.time.temporal.ChronoUnit;
import java.util.ArrayList;
import java.util.List;

import javax.net.ssl.HttpsURLConnection;

final class WeatherApi {
    private static final int MAX_RESPONSE_BYTES = 64 * 1024;

    static final class Place {
        final String label;
        final double latitude;
        final double longitude;

        Place(String label, double latitude, double longitude) {
            this.label = label;
            this.latitude = latitude;
            this.longitude = longitude;
        }

        static Place fromResult(JSONObject result) throws JSONException {
            String name = result.getString("name");
            String label = name;
            String area = result.optString("admin1");
            String country = result.optString("country");
            if (!area.isEmpty() && !area.equals(name)) {
                label += " / " + area;
            }
            if (!country.isEmpty() && !country.equals(name) && !country.equals(area)) {
                label += " / " + country;
            }
            return new Place(label, result.getDouble("latitude"), result.getDouble("longitude"));
        }
    }

    static final class Snapshot {
        final JSONObject current;
        private final JSONObject daily;
        private final JSONObject hourly;
        private final ZoneId zone;

        Snapshot(JSONObject data) throws JSONException {
            current = data.getJSONObject("current");
            daily = data.getJSONObject("daily");
            hourly = data.getJSONObject("hourly");
            zone = ZoneId.of(data.getString("timezone"));
            if (current.isNull("temperature_2m") && current.isNull("relative_humidity_2m")
                    && current.isNull("weather_code")) {
                throw new JSONException("No current weather data");
            }
        }

        long millisUntilNextHour(Instant now) {
            Instant next = now.atZone(zone).truncatedTo(ChronoUnit.HOURS).plusHours(1).toInstant();
            return Math.max(1, Duration.between(now, next).toMillis());
        }

        int dayIndex(Instant now) {
            LocalDate today = now.atZone(zone).toLocalDate();
            JSONArray times = daily.optJSONArray("time");
            for (int i = 0; times != null && i < times.length(); i++) {
                if (!times.isNull(i)
                        && Instant.ofEpochSecond(times.optLong(i)).atZone(zone).toLocalDate().equals(today)) {
                    return i;
                }
            }
            return -1;
        }

        double dayValue(String key, int index) {
            JSONArray values = daily.optJSONArray(key);
            return values == null ? Double.NaN : values.optDouble(index);
        }

        int nextThreeHours(Instant now) {
            JSONArray times = hourly.optJSONArray("time");
            JSONArray odds = hourly.optJSONArray("precipitation_probability");
            long start = now.getEpochSecond();
            long end = start + 3 * 3600;
            int max = -1;
            // Each probability describes the hour ending at the timestamp.
            for (int i = 0; times != null && odds != null && i < Math.min(times.length(), odds.length()); i++) {
                long hourEnd = times.optLong(i);
                if (hourEnd > start && hourEnd - 3600 < end) {
                    max = Math.max(max, odds.optInt(i, -1));
                }
            }
            return max;
        }

        ZonedDateTime nextPrecipitation(Instant now) {
            JSONArray times = hourly.optJSONArray("time");
            JSONArray amounts = hourly.optJSONArray("precipitation");
            if (times == null || amounts == null) {
                return null;
            }
            long start = now.getEpochSecond();
            long end = start + 3 * 3600;
            for (int i = 0; i < Math.min(times.length(), amounts.length()); i++) {
                long hourEnd = times.optLong(i);
                if (hourEnd > start && hourEnd - 3600 < end && amounts.optDouble(i) >= 0.1) {
                    return Instant.ofEpochSecond(hourEnd - 3600).atZone(zone);
                }
            }
            return null;
        }
    }

    static List<Place> search(String query) throws IOException, JSONException {
        Uri url = Uri.parse("https://geocoding-api.open-meteo.com/v1/search").buildUpon()
                .appendQueryParameter("name", query)
                .appendQueryParameter("count", "6")
                .appendQueryParameter("language", "ja")
                .build();
        JSONArray results = get(url).optJSONArray("results");
        List<Place> places = new ArrayList<>();
        for (int i = 0; results != null && i < results.length(); i++) {
            places.add(Place.fromResult(results.getJSONObject(i)));
        }
        return places;
    }

    static JSONObject forecast(Place place) throws IOException, JSONException {
        Uri url = Uri.parse("https://api.open-meteo.com/v1/forecast").buildUpon()
                .appendQueryParameter("latitude", Double.toString(place.latitude))
                .appendQueryParameter("longitude", Double.toString(place.longitude))
                .appendQueryParameter("current", "temperature_2m,relative_humidity_2m,weather_code")
                .appendQueryParameter("hourly", "precipitation_probability,precipitation")
                .appendQueryParameter("daily", "temperature_2m_min,temperature_2m_max,precipitation_probability_max")
                .appendQueryParameter("timeformat", "unixtime")
                .appendQueryParameter("timezone", "auto")
                .appendQueryParameter("forecast_days", "2")
                .build();
        return get(url);
    }

    private static JSONObject get(Uri uri) throws IOException, JSONException {
        HttpsURLConnection connection = (HttpsURLConnection) new URL(uri.toString()).openConnection();
        connection.setConnectTimeout(8_000);
        connection.setReadTimeout(8_000);
        connection.setInstanceFollowRedirects(false);
        try {
            int status = connection.getResponseCode();
            if (status != 200) {
                throw new IOException("Open-Meteo HTTP " + status);
            }
            try (InputStream input = connection.getInputStream()) {
                ByteArrayOutputStream body = new ByteArrayOutputStream();
                byte[] buffer = new byte[4096];
                int count;
                while ((count = input.read(buffer)) != -1) {
                    if (body.size() + count > MAX_RESPONSE_BYTES) {
                        throw new IOException("Open-Meteo response too large");
                    }
                    body.write(buffer, 0, count);
                }
                return new JSONObject(new String(body.toByteArray(), StandardCharsets.UTF_8));
            }
        } finally {
            connection.disconnect();
        }
    }
}
