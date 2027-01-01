package local.deskclock;

import android.os.SystemClock;
import android.util.Xml;

import org.xmlpull.v1.XmlPullParser;
import org.xmlpull.v1.XmlPullParserException;

import java.io.ByteArrayInputStream;
import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.io.InputStream;
import java.net.URI;
import java.net.URISyntaxException;
import java.util.ArrayList;
import java.util.List;

import javax.net.ssl.HttpsURLConnection;

final class NewsFeed {
    private static final int MAX_BYTES = 512 * 1024;
    private static final int TIMEOUT = 8_000;
    private static final String ATOM = "http://www.w3.org/2005/Atom";

    static URI source(String address) {
        try {
            URI uri = new URI(address);
            if (!"https".equalsIgnoreCase(uri.getScheme()) || uri.getHost() == null
                    || uri.getRawUserInfo() != null || uri.getRawFragment() != null) {
                throw new IllegalArgumentException("HTTPS feed URL required");
            }
            return uri;
        } catch (URISyntaxException e) {
            throw new IllegalArgumentException("Invalid feed URL", e);
        }
    }

    static List<String> fetch(URI uri) throws IOException, XmlPullParserException {
        return fetch(uri, 2);
    }

    static List<String> fetch(URI uri, int maxTitles) throws IOException, XmlPullParserException {
        long deadline = SystemClock.elapsedRealtime() + 25_000;
        for (int redirects = 0; redirects <= 3; redirects++) {
            HttpsURLConnection connection = (HttpsURLConnection) uri.toURL().openConnection();
            connection.setConnectTimeout(TIMEOUT);
            connection.setReadTimeout(TIMEOUT);
            connection.setInstanceFollowRedirects(false);
            try {
                int status = connection.getResponseCode();
                if (status == 200) {
                    try (InputStream input = connection.getInputStream()) {
                        return parse(new ByteArrayInputStream(readBody(input, deadline)), maxTitles);
                    }
                }
                String target = connection.getHeaderField("Location");
                if ((status != 301 && status != 302 && status != 303 && status != 307 && status != 308)
                        || target == null || SystemClock.elapsedRealtime() >= deadline) {
                    throw new IOException("Feed HTTP " + status);
                }
                uri = source(uri.resolve(target).toString());
            } finally {
                connection.disconnect();
            }
        }
        throw new IOException("Too many feed redirects");
    }

    private static byte[] readBody(InputStream input, long deadline) throws IOException {
        ByteArrayOutputStream body = new ByteArrayOutputStream();
        byte[] buffer = new byte[4096];
        int length;
        while ((length = input.read(buffer)) != -1) {
            if (body.size() + length > MAX_BYTES || SystemClock.elapsedRealtime() >= deadline) {
                throw new IOException("Feed size or time limit exceeded");
            }
            body.write(buffer, 0, length);
        }
        return body.toByteArray();
    }

    private static List<String> parse(InputStream input, int maxTitles) throws IOException, XmlPullParserException {
        XmlPullParser parser = Xml.newPullParser();
        parser.setFeature(XmlPullParser.FEATURE_PROCESS_NAMESPACES, true);
        parser.setFeature(XmlPullParser.FEATURE_PROCESS_DOCDECL, false);
        parser.setInput(input, null);
        int token;
        do {
            token = parser.nextToken();
            if (token == XmlPullParser.DOCDECL || token == XmlPullParser.END_DOCUMENT) {
                throw new IOException("Unsupported feed XML");
            }
        } while (token != XmlPullParser.START_TAG);
        boolean atom = tag(parser, "feed", ATOM);
        if (!atom && !tag(parser, "rss", "")) {
            throw new IOException("Not an RSS 2.0 or Atom feed");
        }
        String namespace = atom ? ATOM : "";
        String itemTag = atom ? "entry" : "item";
        int itemDepth = atom ? 2 : 3;
        boolean channelFound = atom;
        boolean inChannel = atom;
        boolean inItem = false;
        List<String> titles = new ArrayList<>();
        for (int event = parser.next(); event != XmlPullParser.END_DOCUMENT; event = parser.next()) {
            int depth = parser.getDepth();
            if (event == XmlPullParser.END_TAG) {
                if (depth == itemDepth) {
                    inItem = false;
                }
                if (!atom && depth == 2) {
                    inChannel = false;
                }
            } else if (event == XmlPullParser.START_TAG) {
                if (!atom && depth == 2 && tag(parser, "channel", "")) {
                    channelFound = true;
                    inChannel = true;
                } else if (depth == itemDepth) {
                    inItem = inChannel && tag(parser, itemTag, namespace);
                } else if (inItem && depth == itemDepth + 1 && titles.size() < maxTitles
                        && tag(parser, "title", namespace)) {
                    String title = readTitle(parser);
                    if (!title.isEmpty()) {
                        titles.add(title);
                        inItem = false;
                    }
                }
            }
        }
        if (!channelFound) {
            throw new IOException("Missing RSS channel");
        }
        return titles;
    }

    private static boolean tag(XmlPullParser parser, String name, String namespace) {
        return name.equals(parser.getName()) && namespace.equals(parser.getNamespace());
    }

    private static String readTitle(XmlPullParser parser) throws IOException, XmlPullParserException {
        int depth = parser.getDepth();
        StringBuilder title = new StringBuilder();
        while (parser.next() != XmlPullParser.END_DOCUMENT) {
            if (parser.getEventType() == XmlPullParser.END_TAG && parser.getDepth() == depth) {
                break;
            }
            if (parser.getEventType() == XmlPullParser.TEXT && title.length() < 512) {
                String text = parser.getText();
                title.append(text, 0, Math.min(text.length(), 512 - title.length()));
            }
        }
        String plain = title.toString().replaceAll("[\\s\\p{Z}]+", " ").trim();
        int length = plain.codePointCount(0, plain.length());
        return length > 140 ? plain.substring(0, plain.offsetByCodePoints(0, 140)) + "…" : plain;
    }
}
