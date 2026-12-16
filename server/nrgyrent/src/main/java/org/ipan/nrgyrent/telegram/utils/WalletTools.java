package org.ipan.nrgyrent.telegram.utils;

import java.util.Arrays;
import java.util.regex.Pattern;

import org.ipan.nrgyrent.tron.crypto.Sha256Sm3Hash;
import org.ipan.nrgyrent.tron.utils.Base58;
import org.ipan.nrgyrent.tron.utils.DecodeUtil;

public class WalletTools {
    public static final int TRON_BASE58_LENGTH = 34;
    private static final int TRON_RAW_ADDRESS_LENGTH = 21;
    private static final int TRON_CHECKSUM_LENGTH = 4;
    private static final int MIN_FORMAT_LENGTH = 14;

    public static final Pattern TRON_ADDRESS_PATTERN =
            Pattern.compile("^T[123456789ABCDEFGHJKLMNPQRSTUVWXYZabcdefghijkmnopqrstuvwxyz]{33}$");

    public static boolean isValidTronAddress(String address) {
        if (address == null || address.length() != TRON_BASE58_LENGTH
                || !TRON_ADDRESS_PATTERN.matcher(address).matches()) {
            return false;
        }
        try {
            byte[] decoded = Base58.decode(address);
            if (decoded.length != TRON_RAW_ADDRESS_LENGTH + TRON_CHECKSUM_LENGTH) {
                return false;
            }
            if (decoded[0] != DecodeUtil.ADD_PRE_FIX_BYTE_MAINNET) {
                return false;
            }
            byte[] hash = Sha256Sm3Hash.hashTwice(decoded, 0, TRON_RAW_ADDRESS_LENGTH);
            return Arrays.equals(hash, 0, TRON_CHECKSUM_LENGTH,
                    decoded, TRON_RAW_ADDRESS_LENGTH, TRON_RAW_ADDRESS_LENGTH + TRON_CHECKSUM_LENGTH);
        } catch (IllegalArgumentException e) {
            return false;
        }
    }

    public static String formatTronAddressMd(String address) {
        if (address == null || address.length() < MIN_FORMAT_LENGTH) {
            return address; // Return the original address if it's null or too short
        }

        String firstPart = address.substring(0, 8);
        String lastPart = address.substring(address.length() - 6);
        String middlePart = "\\*\\*\\*\\*";

        return firstPart + middlePart + lastPart;
    }


    public static String formatTronAddress(String address) {
        if (address == null || address.length() < MIN_FORMAT_LENGTH) {
            return address; // Return the original address if it's null or too short
        }

        String firstPart = address.substring(0, 8);
        String lastPart = address.substring(address.length() - 6);
        String middlePart = "****";

        return firstPart + middlePart + lastPart;
    }

    public static String formatTronAddressAndLabel(String address, String label) {
        String formattedAddress = formatTronAddress(address);
        if (label != null && !label.isEmpty()) {
            formattedAddress = formattedAddress + " (" + label + ")";
        }
        return formattedAddress;
    }

    public static String formatTronAddressSuffixOnly(String address) {
        if (address == null || address.length() < 6) {
            return address; // Return the original address if it's null or too short
        }

        String lastPart = address.substring(address.length() - 6);
        return "****" + lastPart;
    }
}
