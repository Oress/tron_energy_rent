package org.ipan.nrgyrent.telegram.utils;

import static org.junit.jupiter.api.Assertions.*;

import org.ipan.nrgyrent.tron.wallet.WalletApi;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.NullAndEmptySource;
import org.junit.jupiter.params.provider.ValueSource;

class WalletToolsTest {

    @ParameterizedTest
    @ValueSource(strings = {
            "TEUbZqhE3LkzsaubZzVLGDvYuYmvgCGXUk",
            "THfnc8XaHUSaEZRPmGLP7qQCS8xn2EWVSE",
            "TXYZopYRdj2D9XRtbG411XZZ3kM5VkAeBf"
    })
    void acceptsValidMainnetTronAddresses(String address) {
        assertTrue(WalletTools.isValidTronAddress(address));
    }

    @ParameterizedTest
    @NullAndEmptySource
    @ValueSource(strings = {
            "T",
            "Test",
            "Thanks",
            "T12345",
            "T123456",
            "TEUbZqhE3LkzsaubZzVLGDvYuYmvgCGXU",    // 33 chars
            "TEUbZqhE3LkzsaubZzVLGDvYuYmvgCGXUk1",  // 35 chars
            "TEUbZqhE3LkzsaubZzVLGDvYuYmvgCGXUj",   // invalid checksum (last char flipped)
            "TEUbZqhE3LkzsaubZzVLGDvYuYmvgCGX0k",   // invalid Base58 char '0'
            " TEUbZqhE3LkzsaubZzVLGDvYuYmvgCGXUk ", // untrimmed
            "1A1zP1eP5QGefi2DMPTfTL5SLmv7DivfNa"    // Bitcoin address (not 'T' / 0x41)
    })
    void rejectsInvalidTronAddresses(String address) {
        assertFalse(WalletTools.isValidTronAddress(address));
    }

    @Test
    void rejectsValidBase58CheckWithWrongPrefixByte() {
        byte[] nonMainnetRaw = new byte[21];
        nonMainnetRaw[0] = (byte) 0xA0; // Shasta/non-mainnet prefix instead of 0x41
        for (int i = 1; i < 21; i++) {
            nonMainnetRaw[i] = (byte) i;
        }
        String encoded = WalletApi.encode58Check(nonMainnetRaw);
        assertFalse(WalletTools.isValidTronAddress(encoded));
    }

    @Test
    void formatTronAddressDoesNotThrowOnShortStrings() {
        assertNull(WalletTools.formatTronAddress(null));
        assertNull(WalletTools.formatTronAddressMd(null));
        for (String shortStr : new String[]{"", "T", "T12345", "Thanks", "T123456", "T123456789012"}) {
            assertEquals(shortStr, WalletTools.formatTronAddress(shortStr));
            assertEquals(shortStr, WalletTools.formatTronAddressMd(shortStr));
        }

        String valid = "TEUbZqhE3LkzsaubZzVLGDvYuYmvgCGXUk";
        assertEquals("TEUbZqhE****gCGXUk", WalletTools.formatTronAddress(valid));
        assertEquals("TEUbZqhE\\*\\*\\*\\*gCGXUk", WalletTools.formatTronAddressMd(valid));
    }
}
