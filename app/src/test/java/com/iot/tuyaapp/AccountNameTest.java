package com.iot.tuyaapp;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertTrue;

import com.iot.tuyaapp.tuya.AccountName;

import org.junit.Test;

public class AccountNameTest {
    @Test
    public void checksUserNames() {
        for (String ok : new String[]{"anna", "Anna_2", " my.home-1 ", "abc"}) assertTrue(ok, AccountName.isUserName(ok));
        for (String bad : new String[]{"", "ab", "1abc", "a b c", "a@b.c", "12345", "abcdefghijklmnopqrstuvwxyz1234567"})
            assertFalse(bad, AccountName.isUserName(bad));
        assertEquals("anna", AccountName.userName(" Anna "));
    }

    @Test
    public void findsCallingCode() {
        assertEquals("86", AccountName.callingCode("cn", "US"));
        assertEquals("44", AccountName.callingCode("", null, "GB"));
        assertEquals("", AccountName.callingCode("", null, "ZZ"));
        assertEquals("1", AccountName.callingCode("CA"));
    }
}
