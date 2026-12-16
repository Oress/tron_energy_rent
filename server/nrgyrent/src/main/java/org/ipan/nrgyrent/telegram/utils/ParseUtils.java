package org.ipan.nrgyrent.telegram.utils;

import java.math.BigDecimal;
import java.math.RoundingMode;
import java.util.regex.Pattern;

import org.ipan.nrgyrent.itrx.AppConstants;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.stereotype.Component;

@Component
public class ParseUtils {
    private static final int MAX_TRX_INPUT_LENGTH = 32;
    private static final Pattern PLAIN_NON_NEGATIVE_DECIMAL =
            Pattern.compile("^(?:[0-9]+(?:\\.[0-9]+)?|\\.[0-9]+)$");

    @Value("${app.rounding.scale:3}")
    private Integer scale = 3;

    public Long parseTrxStrToSunLong(String trxStr) {
        if (trxStr == null) {
            throw new IllegalArgumentException("Invalid TRX amount format: null");
        }
        String normalized = trxStr.trim().replace(",", ".");
        if (normalized.isEmpty() || normalized.length() > MAX_TRX_INPUT_LENGTH
                || !PLAIN_NON_NEGATIVE_DECIMAL.matcher(normalized).matches()) {
            throw new IllegalArgumentException("Invalid TRX amount format: " + trxStr);
        }
        try {
            int effectiveScale = scale != null ? scale : 3;
            BigDecimal trxAmount = new BigDecimal(normalized).setScale(effectiveScale, RoundingMode.HALF_DOWN);
            BigDecimal sunAmount = trxAmount.multiply(AppConstants.trxToSunRate)
                    .setScale(0, RoundingMode.HALF_DOWN);
            long sunAmountLong = sunAmount.longValueExact();
            if (sunAmountLong < 0) {
                throw new IllegalArgumentException("TRX amount cannot be negative: " + trxStr);
            }
            return sunAmountLong;
        } catch (IllegalArgumentException e) {
            throw e;
        } catch (Exception e) {
            throw new IllegalArgumentException("Invalid TRX amount format: " + trxStr, e);
        }
    }

    public static String escapeMarkdown(String text) {
        if (text == null) {
            return "";
        }
        return text
        .replace("_", "\\_")
        .replace("*", "\\*")
        .replace("`", "\\`")
        .replace("[", "\\[")
        .replace("]", "\\]");
    }

    public static String escapeMarkdown2(String text) {
        if (text == null) {
            return "";
        }
        return text
        .replace("_", "\\_")
        .replace("*", "\\*")
        .replace("[", "\\[")
        .replace("]", "\\]")
        .replace("(", "\\(")
        .replace(")", "\\)")
        .replace("~", "\\~")
        .replace("`", "\\`")
        .replace(">", "\\>")
        .replace("#", "\\#")
        .replace("+", "\\+")
        .replace("-", "\\-")
        .replace("=", "\\=")
        .replace("|", "\\|")
        .replace("{", "\\{")
        .replace("}", "\\}")
        .replace(".", "\\.")
        .replace("!", "\\!");
    }
}
