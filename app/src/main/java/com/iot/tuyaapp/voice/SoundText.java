package com.iot.tuyaapp.voice;

import java.text.Normalizer;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.function.UnaryOperator;

/**
 * Compares texts by their sound, because a recognizer often writes a word that only sounds right (窗帘 becomes 创连).
 * A text becomes a list of small parts: a word (Latin, Cyrillic), a syllable (Korean), a character (Japanese) or the
 * pinyin of one Chinese character, all without accents and tones.
 */
final class SoundText {
    /** Where a phrase was found. {@link #score}: 1 = the same sound. */
    static final class Hit {
        final int start, end, length;
        final double score;

        Hit(int start, int end, int length, double score) {
            this.start = start;
            this.end = end;
            this.length = length;
            this.score = score;
        }

        /** A long phrase says more than a short one, but not when it only sounds similar. */
        double weight() {
            return score * score * score * length;
        }
    }

    private final UnaryOperator<String> pinyin;
    private final Map<Integer, String> readings = new HashMap<>();

    /** @param pinyin gives the reading of one Chinese character, e.g. "dēng" */
    SoundText(UnaryOperator<String> pinyin) {
        this.pinyin = pinyin;
    }

    List<String> parts(String text) {
        List<String> parts = new ArrayList<>();
        StringBuilder word = new StringBuilder();
        String s = Normalizer.normalize(text, Normalizer.Form.NFKC).toLowerCase(Locale.ROOT);
        for (int i = 0; i < s.length(); ) {
            int c = s.codePointAt(i);
            i += Character.charCount(c);
            boolean own = isSyllable(c);
            boolean letter = !own && Character.isLetter(c), digit = Character.isDigit(c);
            boolean mark = c == '\'' || c == '’' || Character.getType(c) == Character.NON_SPACING_MARK;
            if (word.length() > 0 && !mark && (!(letter || digit) || digit != Character.isDigit(word.charAt(0)))) {
                parts.add(word.toString());
                word.setLength(0);
            }
            if (c == 'ー') continue; // only makes the vowel longer
            if (Character.isIdeographic(c)) {
                parts.add(readings.computeIfAbsent(c, k -> plain(pinyin.apply(new String(Character.toChars(k))))));
            } else if (own) {
                if (c >= 'ァ' && c <= 'ヶ') c -= 'ァ' - 'ぁ';
                parts.add(plain(new String(Character.toChars(c))));
            } else if (letter || digit) {
                word.append(plain(new String(Character.toChars(c))));
            } else if (c == '%') {
                parts.add("%");
            }
        }
        if (word.length() > 0) parts.add(word.toString());
        return parts;
    }

    private static boolean isSyllable(int c) {
        Character.UnicodeScript script = Character.UnicodeScript.of(c);
        return script == Character.UnicodeScript.HAN || script == Character.UnicodeScript.HANGUL
                || script == Character.UnicodeScript.HIRAGANA || script == Character.UnicodeScript.KATAKANA;
    }

    /** Without accents, tones and voicing marks; a Korean syllable becomes its letters. */
    private static String plain(String s) {
        StringBuilder out = new StringBuilder();
        for (char c : Normalizer.normalize(s, Normalizer.Form.NFD).toLowerCase(Locale.ROOT).toCharArray()) {
            if (Character.getType(c) != Character.NON_SPACING_MARK && c != ' ') out.append(c);
        }
        return out.toString();
    }

    /** The best place of any of these phrases, or null. Used parts are null and never match. */
    Hit find(List<String> text, String... phrases) {
        Hit best = null;
        for (String phrase : phrases) {
            List<String> p = parts(phrase);
            String want = String.join("", p);
            if (want.isEmpty()) continue;
            // Words may be split or joined ("night stand"); syllables of the Asian scripts may not.
            boolean syllables = phrase.codePoints().anyMatch(SoundText::isSyllable);
            int slack = syllables ? 0 : 1;
            boolean exact = want.length() <= 3 || syllables && p.size() == 1;
            for (int start = 0; start < text.size(); start++) {
                StringBuilder got = new StringBuilder();
                for (int end = start; end < text.size() && end - start < p.size() + slack; end++) {
                    if (text.get(end) == null) break;
                    got.append(text.get(end));
                    if (end + 1 - start < p.size() - slack) continue;
                    double score = similarity(got, want);
                    if (score < (exact ? 1 : 0.7)) continue;
                    Hit h = new Hit(start, end + 1, want.length(), score);
                    if (best == null || h.weight() > best.weight()) best = h;
                }
            }
        }
        return best;
    }

    static void use(List<String> text, Hit hit) {
        for (int i = hit.start; i < hit.end; i++) text.set(i, null);
    }

    /** 1 = equal, 0 = nothing in common (edit distance). */
    static double similarity(CharSequence a, CharSequence b) {
        int[] row = new int[b.length() + 1];
        for (int j = 0; j < row.length; j++) row[j] = j;
        for (int i = 1; i <= a.length(); i++) {
            int corner = row[0];
            row[0] = i;
            for (int j = 1; j < row.length; j++) {
                int above = row[j];
                row[j] = Math.min(Math.min(row[j - 1], above) + 1, corner + (a.charAt(i - 1) == b.charAt(j - 1) ? 0 : 1));
                corner = above;
            }
        }
        return 1 - (double) row[b.length()] / Math.max(1, Math.max(a.length(), b.length()));
    }
}
