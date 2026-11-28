package com.benchos.api.shared.validation;

import java.util.Locale;
import java.util.Set;

/**
 * Pure validators and normalizers for Brazilian CPF, CNPJ (numeric & RFB 2026 alphanumeric),
 * and phone numbers (ANATEL DDDs).
 */
public final class BrazilianIdentifiers {

    private static final Set<String> VALID_BR_DDDS = Set.of(
            // SP
            "11", "12", "13", "14", "15", "16", "17", "18", "19",
            // RJ / ES
            "21", "22", "24", "27", "28",
            // MG
            "31", "32", "33", "34", "35", "37", "38",
            // PR / SC
            "41", "42", "43", "44", "45", "46", "47", "48", "49",
            // RS
            "51", "53", "54", "55",
            // DF / GO / TO / MT / MS / AC / RO
            "61", "62", "63", "64", "65", "66", "67", "68", "69",
            // BA / SE
            "71", "73", "74", "75", "77", "79",
            // PE / AL / PB / RN / CE / PI
            "81", "82", "83", "84", "85", "86", "87", "88", "89",
            // PA / AM / RR / AP / MA
            "91", "92", "93", "94", "95", "96", "97", "98", "99"
    );

    private static final int[] CNPJ_WEIGHTS_1 = {5, 4, 3, 2, 9, 8, 7, 6, 5, 4, 3, 2};
    private static final int[] CNPJ_WEIGHTS_2 = {6, 5, 4, 3, 2, 9, 8, 7, 6, 5, 4, 3, 2};

    private BrazilianIdentifiers() {
    }

    public static String digitsOnly(String value) {
        if (value == null) {
            return "";
        }
        return value.replaceAll("\\D", "");
    }

    public static String normalizeDocument(String value) {
        if (value == null) {
            return "";
        }
        return value.toUpperCase(Locale.ROOT).replaceAll("[^0-9A-Z]", "");
    }

    public static boolean isValidCpfOrCnpj(String value) {
        String normalized = normalizeDocument(value);
        if (normalized.length() == 11) {
            return isValidCpf(normalized);
        }
        if (normalized.length() == 14) {
            return isValidCnpj(normalized);
        }
        return false;
    }

    public static boolean isValidCpf(String value) {
        String digits = digitsOnly(value);
        if (digits.length() != 11 || allCharsEqual(digits)) {
            return false;
        }
        int sum1 = 0;
        for (int i = 0; i < 9; i++) {
            sum1 += (digits.charAt(i) - '0') * (10 - i);
        }
        int dv1 = (sum1 * 10) % 11;
        if (dv1 == 10) {
            dv1 = 0;
        }
        if (dv1 != (digits.charAt(9) - '0')) {
            return false;
        }

        int sum2 = 0;
        for (int i = 0; i < 10; i++) {
            sum2 += (digits.charAt(i) - '0') * (11 - i);
        }
        int dv2 = (sum2 * 10) % 11;
        if (dv2 == 10) {
            dv2 = 0;
        }
        return dv2 == (digits.charAt(10) - '0');
    }

    /**
     * Validates both classic numeric CNPJ and RFB 2026 alphanumeric CNPJ
     * ({@code [0-9A-Z]{12}[0-9]{2}}) using the official {@code ASCII - 48} modulo-11 rule.
     */
    public static boolean isValidCnpj(String value) {
        String normalized = normalizeDocument(value);
        if (normalized.length() != 14 || allCharsEqual(normalized)) {
            return false;
        }
        // Last two characters (check digits) must always be numeric
        if (!Character.isDigit(normalized.charAt(12)) || !Character.isDigit(normalized.charAt(13))) {
            return false;
        }

        int sum1 = 0;
        for (int i = 0; i < 12; i++) {
            sum1 += (normalized.charAt(i) - 48) * CNPJ_WEIGHTS_1[i];
        }
        int rem1 = sum1 % 11;
        int dv1 = rem1 < 2 ? 0 : 11 - rem1;
        if (dv1 != (normalized.charAt(12) - '0')) {
            return false;
        }

        int sum2 = 0;
        for (int i = 0; i < 13; i++) {
            sum2 += (normalized.charAt(i) - 48) * CNPJ_WEIGHTS_2[i];
        }
        int rem2 = sum2 % 11;
        int dv2 = rem2 < 2 ? 0 : 11 - rem2;
        return dv2 == (normalized.charAt(13) - '0');
    }

    public static String normalizeBrazilianPhone(String value) {
        String digits = digitsOnly(value);
        if ((digits.length() == 12 || digits.length() == 13) && digits.startsWith("55")) {
            return digits.substring(2);
        }
        return digits;
    }

    /**
     * Validates Brazilian landline (10 digits: valid DDD + [2-5]xxxxxxx) or mobile
     * (11 digits: valid DDD + 9[1-9]xxxxxxx), rejecting repeated local digits.
     */
    public static boolean isValidBrazilianPhone(String value) {
        String digits = normalizeBrazilianPhone(value);
        if (digits.length() != 10 && digits.length() != 11) {
            return false;
        }
        String ddd = digits.substring(0, 2);
        if (!VALID_BR_DDDS.contains(ddd)) {
            return false;
        }
        String local = digits.substring(2);
        if (allCharsEqual(local)) {
            return false;
        }
        if (digits.length() == 11) {
            return local.charAt(0) == '9' && local.charAt(1) != '0';
        }
        char firstLocal = local.charAt(0);
        return firstLocal >= '2' && firstLocal <= '5';
    }

    private static boolean allCharsEqual(String s) {
        if (s.isEmpty()) {
            return true;
        }
        char first = s.charAt(0);
        for (int i = 1; i < s.length(); i++) {
            if (s.charAt(i) != first) {
                return false;
            }
        }
        return true;
    }
}
