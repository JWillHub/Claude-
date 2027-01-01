package io.github.jwillhub.messages;

import android.content.Context;
import android.content.SharedPreferences;

import org.json.JSONArray;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/** Small saved-on-the-phone extras: archive, mute, reactions, quick replies, replies, login codes. */
final class Extras {
    private static SharedPreferences p(Context c) { return Prefs.get(c); }

    // ---------- archive ----------
    static Set<Long> archived(Context c) {
        Set<Long> out = new HashSet<>();
        for (String s : p(c).getStringSet("archived", new HashSet<>())) try { out.add(Long.parseLong(s)); } catch (Exception ignored) { }
        return out;
    }
    static void archive(Context c, long thread, boolean on) {
        Set<String> s = new HashSet<>(p(c).getStringSet("archived", new HashSet<>()));
        if (on) s.add(String.valueOf(thread)); else s.remove(String.valueOf(thread));
        p(c).edit().putStringSet("archived", s).apply();
    }
    static boolean isArchived(Context c, long thread) { return p(c).getStringSet("archived", new HashSet<>()).contains(String.valueOf(thread)); }

    // ---------- pinned to the circles at the top ----------
    static Set<Long> pinned(Context c) {
        Set<Long> out = new HashSet<>();
        for (String s : p(c).getStringSet("pinned", new HashSet<>())) try { out.add(Long.parseLong(s)); } catch (Exception ignored) { }
        return out;
    }
    static void pin(Context c, long thread, boolean on) {
        Set<String> s = new HashSet<>(p(c).getStringSet("pinned", new HashSet<>()));
        if (on) s.add(String.valueOf(thread)); else s.remove(String.valueOf(thread));
        p(c).edit().putStringSet("pinned", s).apply();
    }

    // ---------- mute ----------
    /** muted until this time, Long.MAX_VALUE for until turned back on, 0 for not muted */
    static long mutedUntil(Context c, long thread) {
        long u = p(c).getLong("mute_" + thread, 0);
        if (u != 0 && u < System.currentTimeMillis()) { p(c).edit().remove("mute_" + thread).apply(); return 0; }
        return u;
    }
    static boolean muted(Context c, long thread) { return mutedUntil(c, thread) != 0; }
    static void mute(Context c, long thread, long untilMs) {
        if (untilMs == 0) p(c).edit().remove("mute_" + thread).apply();
        else p(c).edit().putLong("mute_" + thread, untilMs).apply();
    }

    // ---------- quick replies ----------
    static final String[] DEFAULT_QUICK = {"On my way", "Running a little late", "Can't talk right now, I'll call you later", "Sounds good", "Love you"};
    static List<String> quick(Context c) {
        List<String> out = new ArrayList<>();
        String raw = p(c).getString("quick", null);
        if (raw == null) { for (String s : DEFAULT_QUICK) out.add(s); return out; }
        try { JSONArray a = new JSONArray(raw); for (int i = 0; i < a.length(); i++) out.add(a.getString(i)); } catch (Exception ignored) { }
        return out;
    }
    static void setQuick(Context c, List<String> q) { p(c).edit().putString("quick", new JSONArray(q).toString()).apply(); }
    static boolean showQuick(Context c) { return p(c).getBoolean("show_quick", true); }

    // ---------- reactions ----------
    static final String[] EMOJI = {"\u2764\uFE0F", "\uD83D\uDC4D", "\uD83D\uDE02", "\uD83D\uDE2E", "\uD83D\uDE22", "\uD83D\uDC4E", "\u2757", "\u2753"};
    /** the words iPhones and Android phones put in a reaction text, for each emoji above */
    static final String[] VERB = {"Loved", "Liked", "Laughed at", "Emphasized", "Questioned", "Disliked"};
    private static final String[] VERB_EMOJI = {EMOJI[0], EMOJI[1], EMOJI[2], EMOJI[6], EMOJI[7], EMOJI[5]};
    static boolean sendReactions(Context c) { return p(c).getBoolean("send_reactions", true); }

    static String myReaction(Context c, String msgKey) { return p(c).getString("rx_" + msgKey, null); }
    static void setMyReaction(Context c, String msgKey, String emoji) {
        if (emoji == null) p(c).edit().remove("rx_" + msgKey).apply(); else p(c).edit().putString("rx_" + msgKey, emoji).apply();
    }

    /** the text a reaction is sent as, in the style other phones turn into a reaction */
    static String reactionText(String emoji, String body) {
        String quote = body == null ? "" : body.replace('\n', ' ').trim();
        if (quote.length() > 80) quote = quote.substring(0, 80) + "\u2026";
        for (int i = 0; i < VERB_EMOJI.length; i++) if (VERB_EMOJI[i].equals(emoji)) return VERB[i] + " \u201C" + quote + "\u201D";
        return "Reacted " + emoji + " to \u201C" + quote + "\u201D";
    }

    /** a parsed reaction text: {emoji or null when removed, quoted words} */
    private static final Pattern VERB_RX = Pattern.compile("^(Loved|Liked|Disliked|Laughed at|Emphasized|Questioned)\\s+[\u201C\"](.*)[\u201D\"]\\s*$", Pattern.DOTALL);
    private static final Pattern REACTED_RX = Pattern.compile("^Reacted\\s+(\\S+)\\s+to\\s+[\u201C\"](.*)[\u201D\"]\\s*$", Pattern.DOTALL);
    private static final Pattern REMOVED_RX = Pattern.compile("^Removed\\s+(?:a|an)\\s+\\S+(?:\\s+\\S+)?\\s+from\\s+[\u201C\"](.*)[\u201D\"]\\s*$", Pattern.DOTALL);

    static String[] parseReaction(String body) {
        if (body == null || body.length() > 400) return null;
        Matcher m = VERB_RX.matcher(body.trim());
        if (m.matches()) {
            String verb = m.group(1);
            for (int i = 0; i < VERB.length; i++) if (VERB[i].equals(verb)) return new String[]{VERB_EMOJI[i], m.group(2)};
        }
        m = REACTED_RX.matcher(body.trim());
        if (m.matches()) return new String[]{m.group(1), m.group(2)};
        m = REMOVED_RX.matcher(body.trim());
        if (m.matches()) return new String[]{null, m.group(1)};
        return null;
    }

    /** does the quoted part of a reaction point at this message's words? */
    static boolean quotes(String quoted, String body) {
        if (quoted == null || body == null) return false;
        String q = quoted.replace("\u2026", "").replace("...", "").replace('\n', ' ').trim();
        String b = body.replace('\n', ' ').trim();
        if (q.isEmpty()) return false;
        return b.equals(q) || b.startsWith(q) || (q.length() > 12 && b.contains(q));
    }

    // ---------- replies ----------
    /** a reply is sent as a quote line, then the new words, so any phone can read it */
    static String replyText(String quoted, String words) {
        String q = quoted == null ? "" : quoted.replace('\n', ' ').trim();
        if (q.length() > 60) q = q.substring(0, 60) + "\u2026";
        return "\u21AA \u201C" + q + "\u201D\n" + words;
    }
    private static final Pattern REPLY_RX = Pattern.compile("^\u21AA \u201C(.*?)\u201D\\n([\\s\\S]*)$");
    /** {quote, words} or null */
    static String[] parseReply(String body) {
        if (body == null) return null;
        Matcher m = REPLY_RX.matcher(body);
        return m.matches() ? new String[]{m.group(1), m.group(2)} : null;
    }

    // ---------- login codes ----------
    private static final Pattern CODE_WORDS = Pattern.compile("(?i)\\b(code|verification|verify|passcode|pin|otp|one[- ]time|login|log in|sign[- ]in|2fa|security)\\b");
    private static final Pattern CODE = Pattern.compile("(?<![\\d$.,:/-])(?:G-)?(\\d{4,8}|\\d{3}[- ]\\d{3})(?![\\d%:/.,]\\d)");

    /** the login code in a text, or null */
    static String code(String body) {
        if (body == null || body.length() > 600 || !CODE_WORDS.matcher(body).find()) return null;
        Matcher m = CODE.matcher(body);
        while (m.find()) {
            String c = m.group(1).replaceAll("[- ]", "");
            if (c.length() >= 4 && c.length() <= 8) return c;
        }
        return null;
    }

    static void copyCode(Context c, String code) {
        android.content.ClipboardManager cm = c.getSystemService(android.content.ClipboardManager.class);
        android.content.ClipData d = android.content.ClipData.newPlainText("code", code);
        android.os.PersistableBundle extras = new android.os.PersistableBundle();
        extras.putBoolean(android.content.ClipDescription.EXTRA_IS_SENSITIVE, true);
        d.getDescription().setExtras(extras);
        cm.setPrimaryClip(d);
    }

    // ---------- wallpaper ----------
    /** 0 plain, 1 halftone dots, 2 my photo */
    static int wallKind(Context c) { return p(c).getInt("wall", 0); }
    static int wallDim(Context c) { return p(c).getInt("wall_dim", 45); }

    // ---------- drafts: words typed in a chat but not sent yet ----------

    /** one key per set of people, so a chat's draft is found again whichever way the chat is opened */
    static String draftKey(java.util.List<String> people) {
        if (people == null || people.isEmpty()) return null;
        java.util.List<String> k = new java.util.ArrayList<>();
        for (String a : people) {
            String d = a == null ? "" : a.replaceAll("[^0-9]", "");
            k.add(d.length() >= 7 ? d.substring(Math.max(0, d.length() - 10)) : (a == null ? "" : a.trim().toLowerCase(java.util.Locale.ROOT)));
        }
        java.util.Collections.sort(k);
        return "draft_" + android.text.TextUtils.join(",", k);
    }

    static String draft(Context c, java.util.List<String> people) {
        String k = draftKey(people);
        return k == null ? null : p(c).getString(k, null);
    }

    static void setDraft(Context c, java.util.List<String> people, String text) {
        String k = draftKey(people);
        if (k == null) return;
        if (text == null || text.trim().isEmpty()) p(c).edit().remove(k).apply();
        else p(c).edit().putString(k, text).apply();
    }
}
