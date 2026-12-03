package com.example.smsbe.access;

import java.text.Normalizer;
import java.util.Locale;
import java.util.Set;
import java.util.regex.MatchResult;
import java.util.regex.Pattern;

public final class AccountUsername {
    private static final Pattern FORMAT = Pattern.compile("[a-z0-9]{1,91}@qlhs\\.com");
    private static final Pattern WORD = Pattern.compile("[a-z]+");
    private static final Pattern DIACRITICS = Pattern.compile("\\p{M}");
    private static final String DOMAIN = "@qlhs.com";
    public static final String FORMAT_MESSAGE =
            "Tên đăng nhập cần dùng chữ không dấu hoặc chữ số, kết thúc bằng @qlhs.com.";

    private AccountUsername() {}

    public static String normalize(String value) {
        return value.strip().toLowerCase(Locale.ROOT);
    }

    public static boolean isValid(String value) {
        return FORMAT.matcher(value).matches();
    }

    public static String allocate(String displayName, int studentId, Set<String> occupied) {
        String plainName = DIACRITICS.matcher(Normalizer.normalize(normalize(displayName), Normalizer.Form.NFD))
                .replaceAll("").replace('đ', 'd');
        var words = WORD.matcher(plainName).results().map(MatchResult::group).toList();
        var base = new StringBuilder(words.isEmpty() ? "hs" + studentId : words.get(words.size() - 1));
        if (words.size() > 1) {
            base.append(words.get(0));
            for (int i = 1; i < words.size() - 1; i++) base.append(words.get(i).charAt(0));
        }
        for (int attempt = 1; ; attempt++) {
            String suffix = attempt == 1 ? "" : String.valueOf(attempt);
            String candidate = base.substring(0, Math.min(base.length(), 91 - suffix.length())) + suffix + DOMAIN;
            if (occupied.add(candidate)) return candidate;
        }
    }
}
