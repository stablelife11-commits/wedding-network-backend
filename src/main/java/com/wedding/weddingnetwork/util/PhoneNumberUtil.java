package com.wedding.weddingnetwork.util;

import com.wedding.weddingnetwork.exception.BadRequestException;

import java.util.regex.Pattern;

public final class PhoneNumberUtil {

    private static final Pattern E164_PATTERN = Pattern.compile("^\\+[1-9][0-9]{7,14}$");
    private static final Pattern INDIAN_10_DIGIT = Pattern.compile("^[6-9][0-9]{9}$");

    private PhoneNumberUtil() {
    }

    /**
     * Normalizes an Indian or international phone number to strict E.164 format.
     * - Strips spaces, dashes, and parentheses.
     * - 10-digit Indian numbers (starting with 6-9) -> +91XXXXXXXXXX
     * - 11-digit starting with 0 followed by 10-digit Indian number -> +91XXXXXXXXXX
     * - 12-digit starting with 91 followed by 10-digit Indian number -> +91XXXXXXXXXX
     */
    public static String normalizeToE164(String rawPhone) {
        if (rawPhone == null || rawPhone.isBlank()) {
            throw new BadRequestException("Phone number is required");
        }
        String cleaned = rawPhone.trim().replaceAll("[\\s\\-()]+", "");

        if (cleaned.startsWith("00")) {
            cleaned = "+" + cleaned.substring(2);
        }

        if (!cleaned.startsWith("+")) {
            if (INDIAN_10_DIGIT.matcher(cleaned).matches()) {
                cleaned = "+91" + cleaned;
            } else if (cleaned.length() == 11 && cleaned.startsWith("0")
                    && INDIAN_10_DIGIT.matcher(cleaned.substring(1)).matches()) {
                cleaned = "+91" + cleaned.substring(1);
            } else if (cleaned.length() == 12 && cleaned.startsWith("91")
                    && INDIAN_10_DIGIT.matcher(cleaned.substring(2)).matches()) {
                cleaned = "+" + cleaned;
            } else {
                throw new BadRequestException("Invalid phone number format. Provide a valid 10-digit Indian mobile number or E.164 format.");
            }
        }

        if (!E164_PATTERN.matcher(cleaned).matches()) {
            throw new BadRequestException("Invalid E.164 phone number format");
        }
        return cleaned;
    }

    public static String normalizeOptionalToE164(String rawPhone) {
        if (rawPhone == null || rawPhone.isBlank()) {
            return null;
        }
        return normalizeToE164(rawPhone);
    }

    /**
     * Masks a phone number for unauthorized viewers, e.g. +919876543210 -> +91******3210.
     */
    public static String maskPhone(String phoneE164) {
        if (phoneE164 == null || phoneE164.isBlank()) {
            return null;
        }
        if (phoneE164.length() <= 4) {
            return "****";
        }
        String tail = phoneE164.substring(phoneE164.length() - 4);
        String prefix = phoneE164.startsWith("+91") ? "+91" : (phoneE164.startsWith("+") ? "+" : "");
        int maskedLen = Math.max(4, phoneE164.length() - prefix.length() - 4);
        return prefix + "*".repeat(maskedLen) + tail;
    }
}

