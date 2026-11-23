package com.example.smsbe.access;

import java.util.Locale;
import java.util.regex.Pattern;

public final class AccountUsername {
    private static final Pattern FORMAT = Pattern.compile("[a-z0-9]{1,91}@qlhs\\.com");
    public static final String FORMAT_MESSAGE =
            "Tên đăng nhập cần dùng chữ không dấu hoặc chữ số, kết thúc bằng @qlhs.com.";

    private AccountUsername() {}

    public static String normalize(String value) {
        return value.strip().toLowerCase(Locale.ROOT);
    }

    public static boolean isValid(String value) {
        return FORMAT.matcher(value).matches();
    }
}
