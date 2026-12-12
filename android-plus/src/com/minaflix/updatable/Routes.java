package com.minaflix.updatable;

import java.text.Normalizer;
import java.util.Locale;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/** Maps a shared title or a catalog choice to an official Netflix destination. */
public final class Routes {
    static final String APP = "com.netflix.mediaclient";
    private static final String BASE = "https://www.netflix.com/";
    private static final Pattern ID = Pattern.compile("[0-9]{6,11}");
    private static final Pattern LINK = Pattern.compile(
            "(?i:https://(?:www[.])?netflix[.]com)/"
            + "(?:[A-Za-z]{2}(?:-[A-Za-z]{2})?/)?(?:title|watch)/"
            + "([0-9]{6,11})/?(?:[?#].*)?");
    private static final Pattern EXTRA_SITE = Pattern.compile("(?i)\\bwww[.]");

    private Routes() {}

    public enum Result { WATCH, TITLE, BROWSER, UNAVAILABLE }

    @FunctionalInterface
    public interface Launcher {
        boolean launch(String url, String packageName, boolean adjacent);
    }

    private static int asciiDigit(int c) {
        if (c >= '٠' && c <= '٩') return '0' + c - '٠';
        if (c >= '۰' && c <= '۹') return '0' + c - '۰';
        return c;
    }

    /** Fold Arabic and Latin names for search only. Never apply this to a URL. */
    public static String normalize(String value) {
        if (value == null) return "";
        String input = Normalizer.normalize(value, Normalizer.Form.NFKD).toLowerCase(Locale.ROOT);
        StringBuilder output = new StringBuilder(input.length());
        boolean space = false;
        for (int i = 0; i < input.length();) {
            int c = input.codePointAt(i);
            i += Character.charCount(c);
            int type = Character.getType(c);
            if (c == 'ـ' || type == Character.NON_SPACING_MARK || type == Character.COMBINING_SPACING_MARK
                    || type == Character.ENCLOSING_MARK || type == Character.FORMAT) continue;
            if (!Character.isLetterOrDigit(c)) {
                space = output.length() != 0;
                continue;
            }
            if (space) output.append(' ');
            space = false;
            if (c == 'ى') c = 'ي';
            if (c == 'ة') c = 'ه';
            if (c == 'ٱ') c = 'ا';
            output.appendCodePoint(asciiDigit(c));
        }
        return output.toString();
    }

    private static boolean boundary(char c) {
        return Character.isWhitespace(c) || Character.isSpaceChar(c)
                || c == '\u200e' || c == '\u200f' || c == '\u061c';
    }

    /** Accept a standalone ID, or one direct Netflix link embedded in a share message. */
    public static String sharedId(String text) {
        if (text == null) return null;
        int pair = text.indexOf("//");
        if (pair < 0) {
            int a = 0, b = text.length();
            while (a < b && boundary(text.charAt(a))) a++;
            while (a < b && boundary(text.charAt(b - 1))) b--;
            if (b - a < 6 || b - a > 11) return null;
            StringBuilder value = new StringBuilder(b - a);
            for (int i = a; i < b; i++) {
                int c = asciiDigit(text.charAt(i));
                if (c < '0' || c > '9') return null;
                value.append((char)c);
            }
            return value.toString();
        }
        // No nested links, protocol-relative links or multiple link choices.
        if (pair < 6 || pair != text.lastIndexOf("//")) return null;
        int start = pair - 6; // "https:" precedes the two slashes
        if (start > 0 && !boundary(text.charAt(start - 1))
                && "([<«“‘\"'".indexOf(text.charAt(start - 1)) < 0) return null;
        int end = pair + 2;
        while (end < text.length() && !boundary(text.charAt(end))) end++;
        if (EXTRA_SITE.matcher(text).region(0, start).find()
                || EXTRA_SITE.matcher(text).region(end, text.length()).find()) return null;
        while (end > pair + 2 && ")]>»”’\"'،؛؟!…,".indexOf(text.charAt(end - 1)) >= 0) end--;
        if (end > pair + 2 && text.charAt(end - 1) == '.') end--;
        // Android can use Unicode case folding for (?i). Only ASCII is valid in the
        // scheme, host and supported Netflix paths, regardless of the user locale.
        for (int i = start; i < end; i++) {
            char c = text.charAt(i);
            if (c == '?' || c == '#') break;
            if (c > 127) return null;
        }
        Matcher match = LINK.matcher(text).region(start, end);
        return match.matches() ? match.group(1) : null;
    }

    private static String checked(String id) {
        if (id == null || !ID.matcher(id).matches()) throw new IllegalArgumentException("Invalid title ID");
        return id;
    }

    public static String title(String id) { return BASE + "title/" + checked(id); }
    public static String watch(String id) { return BASE + "watch/" + checked(id); }

    private static boolean send(String url, boolean adjacent, Launcher launcher) {
        return launcher.launch(url, APP, adjacent) || (adjacent && launcher.launch(url, APP, false));
    }

    /** Result names the accepted launch request. Playback remains under Netflix's control. */
    public static Result open(String id, boolean tryWatch, boolean adjacent, Launcher launcher) {
        String detail = title(id);
        if (tryWatch && send(watch(id), adjacent, launcher)) return Result.WATCH;
        if (send(detail, adjacent, launcher)) return Result.TITLE;
        return launcher.launch(detail, null, false) ? Result.BROWSER : Result.UNAVAILABLE;
    }
}
