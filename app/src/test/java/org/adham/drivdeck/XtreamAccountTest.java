package org.adham.drivdeck;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertTrue;

import org.junit.Test;

public final class XtreamAccountTest {
    private static final long NOW = 1_798_761_600_000L;

    @Test
    public void activeAccountParsesAllReportedFields() {
        String json = "{\"user_info\":{\"username\":\"u\",\"status\":\"Active\",\"auth\":1,"
                + "\"exp_date\":\"1798848000\",\"max_connections\":\"2\",\"active_cons\":\"1\","
                + "\"allowed_output_formats\":[\"m3u8\",\"ts\"]},"
                + "\"server_info\":{\"timezone\":\"Europe/Berlin\"}}";
        XtreamAccount account = XtreamAccount.parse(json);
        assertTrue(account.parsed);
        assertTrue(account.authorized);
        assertEquals("Active", account.status);
        assertEquals(1_798_848_000_000L, account.expiryMillis);
        assertEquals(2, account.maxConnections);
        assertEquals(1, account.activeConnections);
        assertEquals(2, account.formats.size());
        assertEquals("m3u8", account.formats.get(0));
        assertEquals("ts", account.formats.get(1));
        assertEquals("Europe/Berlin", account.timezone);
        assertEquals(1, account.remainingDays(NOW));
        assertEquals(7, account.remainingDays(1_798_848_000_000L - 7 * 86_400_000L));
    }

    @Test
    public void expiredDateReportsZeroDaysLeft() {
        XtreamAccount account = XtreamAccount.parse(
                "{\"user_info\":{\"status\":\"Active\",\"auth\":1,\"exp_date\":\"1000\"}}");
        assertTrue(account.parsed);
        assertTrue(account.authorized);
        assertEquals(0, account.remainingDays(NOW));
    }

    @Test
    public void nullExpiryIsUnknownAndNotInvented() {
        XtreamAccount account = XtreamAccount.parse(
                "{\"user_info\":{\"status\":\"Active\",\"auth\":1,\"exp_date\":null}}");
        assertTrue(account.parsed);
        assertEquals(0, account.expiryMillis);
        assertEquals(-1, account.remainingDays(NOW));
        assertEquals(-1, account.maxConnections);
        assertEquals(-1, account.activeConnections);
        assertTrue(account.formats.isEmpty());
        assertEquals("", account.timezone);
    }

    @Test
    public void failedAuthOrInactiveStatusIsNotAuthorized() {
        XtreamAccount badAuth = XtreamAccount.parse(
                "{\"user_info\":{\"auth\":0,\"status\":\"Active\"}}");
        assertTrue(badAuth.parsed);
        assertFalse(badAuth.authorized);
        XtreamAccount expired = XtreamAccount.parse(
                "{\"user_info\":{\"auth\":1,\"status\":\"Expired\"}}");
        assertTrue(expired.parsed);
        assertFalse(expired.authorized);
        assertEquals("Expired", expired.status);
    }

    @Test
    public void numericValuesAreAccepted() {
        XtreamAccount account = XtreamAccount.parse(
                "{\"user_info\":{\"status\":\"Trial\",\"auth\":1,\"exp_date\":1798848000,"
                        + "\"max_connections\":3,\"active_cons\":0}}");
        assertTrue(account.parsed);
        assertTrue(account.authorized);
        assertEquals(1_798_848_000_000L, account.expiryMillis);
        assertEquals(3, account.maxConnections);
        assertEquals(0, account.activeConnections);
    }

    @Test
    public void unexpectedResponsesAreUnparsed() {
        assertFalse(XtreamAccount.parse(null).parsed);
        assertFalse(XtreamAccount.parse("").parsed);
        assertFalse(XtreamAccount.parse("not json").parsed);
        assertFalse(XtreamAccount.parse("{\"status\":\"error\"}").parsed);
    }
}
