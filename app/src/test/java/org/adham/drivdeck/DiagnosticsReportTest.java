package org.adham.drivdeck;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertTrue;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;
import org.junit.Test;

public class DiagnosticsReportTest {
    @Test
    public void linksLoseTheirCredentialsAndPaths() {
        String clean = DiagnosticsReport.sanitize(
                "open http://alice:s3cret@provider.example:8080/live/alice/s3cret/123.ts"
                        + "?username=alice&password=s3cret now");
        assertFalse(clean.contains("alice"));
        assertFalse(clean.contains("s3cret"));
        assertFalse(clean.contains("123.ts"));
        assertEquals("open http://provider.example:8080/… now", clean);

        assertEquals("stream https://cdn.example/… failed",
                DiagnosticsReport.sanitize("stream https://cdn.example/a/b/frag.m3u8 failed"));
        assertEquals("plain https://host.example",
                DiagnosticsReport.sanitize("plain https://host.example"));
    }

    @Test
    public void secretsInPairsAndBearerTokensAreMasked() {
        String pairs = DiagnosticsReport.sanitize(
                "login password=hunter2 user=bob token: abc123 username=alice");
        assertFalse(pairs.contains("hunter2"));
        assertFalse(pairs.contains("abc123"));
        assertFalse(pairs.contains("bob"));
        assertFalse(pairs.contains("alice"));
        assertTrue(pairs.contains("password=***"));
        assertTrue(pairs.contains("token: ***"));

        String json = DiagnosticsReport.sanitize("{\"password\":\"p@ss\",\"user\":\"u1\"}");
        assertFalse(json.contains("p@ss"));
        assertFalse(json.contains("u1"));
        assertTrue(json.contains("\"password\":\"***\""));

        String bearer = DiagnosticsReport.sanitize("Authorization: Bearer eyJhbGciOi.payload.sig");
        assertFalse(bearer.contains("eyJhbGciOi"));
        assertTrue(bearer.contains("***"));

        assertEquals("motion 40 kmh=40", DiagnosticsReport.sanitize("motion 40 kmh=40"));
    }

    @Test
    public void recentErrorsKeepOnlyErrorLinesInOrderAndStaySanitized() {
        List<String> log = new ArrayList<>();
        log.add("12-21 10:00:00.000 motion start");
        log.add("12-21 10:00:01.000 map limit unavailable (attempt 1)");
        log.add("12-21 10:00:02.000 motion 30 kmh=30");
        log.add("12-21 10:00:03.000 DriveCarActivity.onCreate failed: "
                + "java.io.IOException http://u:p@host.example/live/u/p/1.ts");
        List<String> errors = DiagnosticsReport.recentErrors(log);
        assertEquals(2, errors.size());
        assertTrue(errors.get(0).contains("map limit unavailable"));
        assertTrue(errors.get(1).contains("onCreate failed"));
        assertFalse(errors.get(1).contains("p@host"));
        assertFalse(errors.get(1).contains("/live/u/p"));

        List<String> many = new ArrayList<>();
        for (int i = 0; i < 40; i++) {
            many.add("error number " + i);
        }
        List<String> capped = DiagnosticsReport.recentErrors(many);
        assertEquals(DiagnosticsReport.MAX_ERROR_LINES, capped.size());
        assertTrue(capped.get(0).endsWith("error number " + (40 - DiagnosticsReport.MAX_ERROR_LINES)));
        assertTrue(capped.get(capped.size() - 1).endsWith("error number 39"));
        assertTrue(DiagnosticsReport.recentErrors(new ArrayList<>()).isEmpty());
        assertTrue(DiagnosticsReport.recentErrors(null).isEmpty());
    }

    @Test
    public void durationsReadNaturallyAndMissingOnesAreEmpty() {
        assertEquals("", DiagnosticsReport.formatDuration(-1));
        assertEquals("0 s", DiagnosticsReport.formatDuration(0));
        assertEquals("45 s", DiagnosticsReport.formatDuration(45_000));
        assertEquals("2 min", DiagnosticsReport.formatDuration(120_000));
        assertEquals("1 h 00 min", DiagnosticsReport.formatDuration(3_600_000));
        assertEquals("1 h 05 min", DiagnosticsReport.formatDuration(3_900_000));
        assertEquals("", DiagnosticsReport.formatTimestamp(0));
        assertEquals(16, DiagnosticsReport.formatTimestamp(1_000_000_000_000L).length());
    }

    @Test
    public void playbackAndNetworkKeysCoverEveryCase() {
        assertEquals(DiagnosticsReport.UNAVAILABLE, DiagnosticsReport.playbackKey(0, false));
        assertEquals(DiagnosticsReport.UNAVAILABLE, DiagnosticsReport.playbackKey(-1, true));
        assertEquals("playing", DiagnosticsReport.playbackKey(3, true));
        assertEquals("buffering", DiagnosticsReport.playbackKey(2, false));
        assertEquals("paused", DiagnosticsReport.playbackKey(3, false));
        assertEquals("ended", DiagnosticsReport.playbackKey(4, false));
        assertEquals("idle", DiagnosticsReport.playbackKey(1, false));

        assertEquals("none", DiagnosticsReport.networkKey(false, false, false, false, false));
        assertEquals("wifi", DiagnosticsReport.networkKey(true, false, false, true, false));
        assertEquals("ethernet", DiagnosticsReport.networkKey(false, true, false, false, false));
        assertEquals("usb", DiagnosticsReport.networkKey(false, false, true, false, false));
        assertEquals("cellular", DiagnosticsReport.networkKey(false, false, false, true, false));
        assertEquals("other", DiagnosticsReport.networkKey(false, false, false, false, true));
    }

    @Test
    public void reportListsEveryRowAndSanitizesIt() {
        List<String[]> rows = Arrays.asList(
                new String[]{"App version", "0.7.28 (41)"},
                new String[]{"Active playback source",
                        "http://u:p@host.example/live/u/p/1.ts password=hunter2"});
        String empty = DiagnosticsReport.report("AZAuto diagnostics", "Generated: today",
                rows, "Recent sanitized errors", new ArrayList<>(), "No recent errors");
        assertTrue(empty.startsWith("AZAuto diagnostics\nGenerated: today\n"));
        assertTrue(empty.contains("App version: 0.7.28 (41)\n"));
        assertFalse(empty.contains("hunter2"));
        assertFalse(empty.contains("u:p@host"));
        assertTrue(empty.contains("Recent sanitized errors\nNo recent errors\n"));

        String withErrors = DiagnosticsReport.report("AZAuto diagnostics", "",
                rows, "Recent sanitized errors",
                Arrays.asList("fail token=abc123"), "No recent errors");
        assertFalse(withErrors.contains("abc123"));
        assertTrue(withErrors.contains("- fail token=***"));
        assertFalse(withErrors.contains("No recent errors"));
    }
}
