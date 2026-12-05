/*

 This is the source code of exteraGram for Android.

 We do not and cannot prevent the use of our code,
 but be respectful and credit the original author.

 Copyright @exteraGram, 2022-2026

 Licensed under the GNU GPL v. 3 or later, with the additional terms
 in ADDITIONAL_TERMS.md at the root of the repository.

*/

package com.exteragram.messenger.backup;

import android.text.TextUtils;

import androidx.annotation.NonNull;

import org.telegram.messenger.ApplicationLoader;
import org.telegram.messenger.FileLog;

import java.nio.charset.StandardCharsets;

public class InvisibleEncryptor {
    private static final String CHARACTERS = " ​‌‏ ⁪⁫⁬⁭⁮⁯";

    private static String toStr(int value) {
        StringBuilder result = new StringBuilder();
        while (value > 0) {
            result.insert(0, CHARACTERS.charAt(value % CHARACTERS.length()));
            value /= CHARACTERS.length();
        }
        return result.toString();
    }

    private static int toNum(String encoded) {
        int number = 0;
        int base = CHARACTERS.length();
        for (int i = 0; i < encoded.length(); i++) {
            char ch = encoded.charAt(i);
            int digit = CHARACTERS.indexOf(ch);
            if (digit < 0) {
                throw new IllegalArgumentException("Unexpected character in encoded payload");
            }
            number = number * base + digit;
        }
        return number;
    }

    public static String encode(@NonNull String source) {
        try {
            byte[] bytes = source.getBytes(StandardCharsets.UTF_8);
            if (bytes.length == 0) {
                return "  ";
            }
            String[] plainText = new String[bytes.length];
            for (int i = 0; i < plainText.length; i++) {
                plainText[i] = toStr(bytes[i] & 255);
            }
            return "  " + String.join(" ", plainText);
        } catch (Exception e) {
            if (ApplicationLoader.applicationContext != null) {
                FileLog.e(e);
            }
            return source;
        }
    }

    public static String decode(@NonNull String source) {
        if (!source.startsWith("  ")) {
            return source;
        }
        try {
            String stripped = source.substring("  ".length());
            if (stripped.isEmpty()) {
                return "";
            }
            String[] encodedText = stripped.split(" ", -1);
            byte[] plainText = new byte[encodedText.length];
            for (int i = 0; i < plainText.length; i++) {
                plainText[i] = (byte) toNum(encodedText[i]);
            }
            return new String(plainText, StandardCharsets.UTF_8);
        } catch (Exception e) {
            if (ApplicationLoader.applicationContext != null) {
                FileLog.e(e);
            }
            return source;
        }
    }

    public static boolean isEncrypted(String source) {
        if (TextUtils.isEmpty(source)) {
            return false;
        }
        return source.matches("^" + "  " + "([" + CHARACTERS + "\\s]*)");
    }
}
