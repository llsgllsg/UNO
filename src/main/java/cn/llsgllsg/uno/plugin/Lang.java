package cn.llsgllsg.uno.plugin;

import java.io.BufferedReader;
import java.io.InputStream;
import java.io.InputStreamReader;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.HashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.logging.Level;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/**
 * Tiny offline phrase-table translator.
 * <p>
 * Every player-facing MiniMessage string in the source is written in Simplified Chinese (the
 * original language of the plugin). The default {@code zh_cn} returns those strings untouched.
 * For the other supported languages a TSV table ({@code lang/<code>.txt} inside the jar) maps
 * Chinese phrases to translations; {@link #tr(String)} replaces the phrases in text segments
 * while leaving MiniMessage tags (&lt;gold&gt;, &lt;click:...&gt; ...) untouched.
 * <p>
 * Longest phrase wins, so a complete sentence key takes precedence over its shorter parts.
 */
public final class Lang {

    public static final String[] CODES = {"zh_cn", "en_us", "fr_fr", "de_de", "ja_jp", "es_es"};
    private static final Pattern TAGS = Pattern.compile("<[^>]+>");

    private static volatile String code = "zh_cn";
    private static volatile Map<String, String> dict = Map.of();
    private static volatile Pattern pattern = null;

    private Lang() {
    }

    public static String code() {
        return code;
    }

    public static boolean known(String c) {
        if (c == null) return false;
        for (String k : CODES) if (k.equals(c)) return true;
        return false;
    }

    public static String normalize(String requested) {
        String c = requested == null ? "zh_cn" : requested.trim().toLowerCase(Locale.ROOT).replace('-', '_');
        return known(c) ? c : "zh_cn";
    }

    /** Loads the phrase table for the given language code; unknown codes fall back to zh_cn. */
    public static void load(String requested) {
        String c = normalize(requested);
        code = c;
        if (c.equals("zh_cn")) {
            dict = Map.of();
            pattern = null;
            return;
        }
        Map<String, String> map = new HashMap<>();
        String path = "/lang/" + c + ".txt";
        try (InputStream in = Lang.class.getResourceAsStream(path)) {
            if (in == null) {
                code = "zh_cn";
                dict = Map.of();
                pattern = null;
                return;
            }
            BufferedReader r = new BufferedReader(new InputStreamReader(in, StandardCharsets.UTF_8));
            String line;
            while ((line = r.readLine()) != null) {
                if (line.isEmpty() || line.startsWith("#")) continue;
                int tab = line.indexOf('\t');
                if (tab <= 0 || tab == line.length() - 1) continue;
                map.put(unescape(line.substring(0, tab)), unescape(line.substring(tab + 1)));
            }
        } catch (Exception e) {
            java.util.logging.Logger.getLogger("UNO").log(Level.WARNING, "Failed to load language table " + path, e);
            code = "zh_cn";
            dict = Map.of();
            pattern = null;
            return;
        }
        dict = map;
        List<String> keys = new ArrayList<>(map.keySet());
        keys.sort(Comparator.comparingInt(String::length).reversed());
        StringBuilder sb = new StringBuilder();
        for (String k : keys) {
            if (sb.length() > 0) sb.append('|');
            sb.append(Pattern.quote(k));
        }
        pattern = keys.isEmpty() ? null : Pattern.compile(sb.toString());
    }

    private static String unescape(String s) {
        if (s.indexOf('\\') < 0) return s;
        StringBuilder sb = new StringBuilder(s.length());
        for (int i = 0; i < s.length(); i++) {
            char c = s.charAt(i);
            if (c != '\\' || i + 1 >= s.length()) {
                sb.append(c);
                continue;
            }
            char n = s.charAt(++i);
            switch (n) {
                case 'n' -> sb.append('\n');
                case 't' -> sb.append('\t');
                case 'r' -> sb.append('\r');
                case '\\' -> sb.append('\\');
                default -> sb.append('\\').append(n);
            }
        }
        return sb.toString();
    }

    /**
     * Translates a MiniMessage string phrase by phrase. Keys are the source literals (including
     * any MiniMessage tags they contain); longest key wins. Translation values keep their tags.
     */
    public static String tr(String miniMessage) {
        Pattern p = pattern;
        if (p == null || miniMessage == null || miniMessage.isEmpty()) return miniMessage;
        Map<String, String> d = dict;
        Matcher m = p.matcher(miniMessage);
        boolean found = false;
        StringBuilder sb = new StringBuilder(miniMessage.length() + 16);
        while (m.find()) {
            found = true;
            String rep = d.get(m.group());
            m.appendReplacement(sb, Matcher.quoteReplacement(rep == null ? m.group() : rep));
        }
        if (!found) return miniMessage;
        m.appendTail(sb);
        return sb.toString();
    }
}
