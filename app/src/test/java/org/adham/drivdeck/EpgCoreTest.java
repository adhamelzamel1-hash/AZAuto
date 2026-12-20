package org.adham.drivdeck;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertNotNull;
import static org.junit.Assert.assertNull;
import static org.junit.Assert.assertTrue;

import org.junit.Test;

import java.io.ByteArrayInputStream;
import java.io.ByteArrayOutputStream;
import java.io.File;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.Collections;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.TimeZone;
import java.util.zip.GZIPOutputStream;

public class EpgCoreTest {
    private static final String XMLTV = "<?xml version=\"1.0\" encoding=\"UTF-8\"?>\n"
            + "<!DOCTYPE tv SYSTEM \"xmltv.dtd\">\n"
            + "<tv generator-info-name=\"test\">\n"
            + "  <channel id=\"cnn.de\"><display-name lang=\"de\">CNN HD</display-name></channel>\n"
            + "  <channel id=\"sports.1\"><display-name>Sport One</display-name>"
            + "<display-name>Sport One FHD</display-name></channel>\n"
            + "  <programme start=\"20261220180000 +0100\" stop=\"20261220190000 +0100\" "
            + "channel=\"cnn.de\"><title>News &amp; Views</title>"
            + "<desc>Evening bulletin</desc></programme>\n"
            + "  <programme start=\"20261220190000 +0000\" stop=\"20261220200000 +0000\" "
            + "channel=\"cnn.de\"><title>World Report</title></programme>\n"
            + "  <programme start=\"20261220180000 +0000\" stop=\"20261220213000 +0000\" "
            + "channel=\"sports.1\"><title>Match Day</title></programme>\n"
            + "</tv>\n";

    private static final long T18_UTC = EpgXmltv.parseXmltvTime("20261220180000 +0000");

    private static final class Collector implements EpgXmltv.Sink {
        final List<EpgProgramme> programmes = new ArrayList<>();
        final Map<String, List<String>> channels = new HashMap<>();

        @Override
        public void onChannel(String id, List<String> names) {
            channels.put(id, new ArrayList<>(names));
        }

        @Override
        public void onProgramme(EpgProgramme programme) {
            programmes.add(programme);
        }
    }

    @Test
    public void parsesXmltvTimeWithOffsets() {
        long utc = EpgXmltv.parseXmltvTime("20261220180000 +0000");
        assertEquals(utc, EpgXmltv.parseXmltvTime("20261220180000"));
        assertEquals(utc, EpgXmltv.parseXmltvTime("20261220190000 +0100"));
        assertEquals(utc, EpgXmltv.parseXmltvTime("20261220130000-0500"));
        assertEquals(utc, EpgXmltv.parseXmltvTime("20261220180000 Z"));
        assertEquals(utc + 30 * 60_000L, EpgXmltv.parseXmltvTime("20261220183000"));
        assertEquals(-1, EpgXmltv.parseXmltvTime("not a time"));
        assertEquals(-1, EpgXmltv.parseXmltvTime("20261345180000 +0000"));
    }

    @Test
    public void streamsXmltvAndDecodesEntities() throws Exception {
        Collector collector = new Collector();
        int count = EpgXmltv.parse(new ByteArrayInputStream(XMLTV.getBytes(StandardCharsets.UTF_8)),
                collector, null, 0);
        assertEquals(3, count);
        assertEquals(3, collector.programmes.size());
        assertEquals(2, collector.channels.size());
        assertTrue(collector.channels.get("sports.1").contains("Sport One FHD"));
        EpgProgramme first = collector.programmes.get(0);
        assertEquals("cnn.de", first.channelId);
        assertEquals("News & Views", first.title);
        assertEquals("Evening bulletin", first.description);
        // The sample listing carries "+0100", so 18:00 local is 17:00 UTC.
        assertEquals(T18_UTC - 3_600_000L, first.startMillis);
        assertEquals(T18_UTC, first.endMillis);
    }

    @Test
    public void readsGzipCompressedXmltv() throws Exception {
        ByteArrayOutputStream compressed = new ByteArrayOutputStream();
        try (GZIPOutputStream gzip = new GZIPOutputStream(compressed)) {
            gzip.write(XMLTV.getBytes(StandardCharsets.UTF_8));
        }
        Collector collector = new Collector();
        int count = EpgXmltv.parse(new ByteArrayInputStream(compressed.toByteArray()),
                collector, null, 0);
        assertEquals(3, count);
        assertEquals(2, collector.channels.size());
    }

    @Test
    public void filtersByTvgIdAndByNormalizedName() throws Exception {
        IptvParser.Channel byId = new IptvParser.Channel("a", "Whatever", "g", "", "u", "c",
                Collections.<String>emptyList(), "CNN.DE", "", 0, "", "");
        EpgXmltv.Filter idFilter = EpgMatcher.buildFilter(Collections.singletonList(byId), null);
        Collector idCollector = new Collector();
        assertEquals(2, EpgXmltv.parse(new ByteArrayInputStream(XMLTV.getBytes(StandardCharsets.UTF_8)),
                idCollector, idFilter, 0));
        assertEquals(1, idCollector.channels.size());
        assertTrue(idCollector.channels.containsKey("cnn.de"));

        IptvParser.Channel byName = new IptvParser.Channel("b", "Sport One HD", "g", "", "u", "c");
        EpgXmltv.Filter nameFilter = EpgMatcher.buildFilter(Collections.singletonList(byName), null);
        Collector nameCollector = new Collector();
        assertEquals(1, EpgXmltv.parse(new ByteArrayInputStream(XMLTV.getBytes(StandardCharsets.UTF_8)),
                nameCollector, nameFilter, 0));
        assertEquals("Match Day", nameCollector.programmes.get(0).title);
        assertTrue(nameCollector.channels.containsKey("sports.1"));
    }

    @Test
    public void parserDropsProgrammesThatEndedBeforeRetention() throws Exception {
        Collector collector = new Collector();
        long cutoff = T18_UTC + 30 * 60_000L;
        int count = EpgXmltv.parse(new ByteArrayInputStream(XMLTV.getBytes(StandardCharsets.UTF_8)),
                collector, null, cutoff);
        assertEquals(2, count);
        assertTrue(collector.programmes.get(0).title.equals("World Report")
                || collector.programmes.get(0).title.equals("Match Day"));
    }

    @Test
    public void parsesXtreamListingsWithBase64AndFallbacks() {
        String title = java.util.Base64.getEncoder().encodeToString(
                "Evening News".getBytes(StandardCharsets.UTF_8));
        String desc = java.util.Base64.getEncoder().encodeToString(
                "Main bulletin".getBytes(StandardCharsets.UTF_8));
        long start = T18_UTC / 1000L;
        long stop = start + 3600L;
        String json = "{\"epg_listings\":["
                + "{\"id\":\"1\",\"epg_id\":\"55\",\"title\":\"" + title + "\","
                + "\"description\":\"" + desc + "\",\"channel_id\":\"cnn.de\","
                + "\"start\":\"2026-12-20 18:00:00\",\"end\":\"2026-12-20 19:00:00\","
                + "\"start_timestamp\":\"" + start + "\",\"stop_timestamp\":\"" + stop + "\"},"
                + "{\"id\":\"2\",\"title\":\"Plain Title\",\"description\":\"raw text\","
                + "\"start\":\"2026-12-20 19:00:00\",\"end\":\"2026-12-20 20:00:00\"}"
                + "]}";
        List<EpgProgramme> programmes = EpgListings.parse(json, "fallback", 0);
        assertEquals(2, programmes.size());
        assertEquals("Evening News", programmes.get(0).title);
        assertEquals("Main bulletin", programmes.get(0).description);
        assertEquals("cnn.de", programmes.get(0).channelId);
        assertEquals(start * 1000L, programmes.get(0).startMillis);
        assertEquals(stop * 1000L, programmes.get(0).endMillis);
        assertEquals("Plain Title", programmes.get(1).title);
        assertEquals("raw text", programmes.get(1).description);
        assertEquals("fallback", programmes.get(1).channelId);
        assertEquals(T18_UTC + 3_600_000L, programmes.get(1).startMillis);
    }

    @Test
    public void parsesShortEpgUnderProgramsKey() {
        long start = T18_UTC / 1000L;
        String json = "{\"results_count\":\"2\",\"programs\":["
                + "{\"title\":\"Match Day\",\"description\":\"\",\"stream_id\":\"77\","
                + "\"start_timestamp\":\"" + start + "\",\"stop_timestamp\":\"" + (start + 1800) + "\"},"
                + "{\"title\":\"No Times\"}"
                + "]}";
        List<EpgProgramme> programmes = EpgListings.parse(json, "stream:77", 0);
        assertEquals(1, programmes.size());
        assertEquals("Match Day", programmes.get(0).title);
        assertEquals("stream:77", programmes.get(0).channelId);
        assertEquals(start * 1000L, programmes.get(0).startMillis);
        assertEquals((start + 1800) * 1000L, programmes.get(0).endMillis);
    }

    @Test
    public void cacheRoundTripPrunesExpiredAndLooksUpCaseInsensitively() throws Exception {
        File dir = java.nio.file.Files.createTempDirectory("epg-cache-test").toFile();
        File file = EpgCache.fileFor(dir, "source-1");
        EpgCache.Data data = new EpgCache.Data();
        data.setUpdatedAt(T18_UTC);
        data.putNames("CNN.DE", Arrays.asList("CNN HD", "CNN International"));
        data.putChannel("CNN.DE", Arrays.asList(
                new EpgProgramme("CNN.DE", "Old", "expired", T18_UTC - 26 * 3_600_000L,
                        T18_UTC - 25 * 3_600_000L),
                new EpgProgramme("CNN.DE", "Now & Next", "Line 1\nLine 2", T18_UTC,
                        T18_UTC + 3_600_000L)));
        EpgCache.write(file, data, T18_UTC + 3_600_000L - 1000L);
        assertTrue(file.exists());

        EpgCache.Data restored = EpgCache.read(file, T18_UTC + 3_600_000L - 1000L);
        assertEquals(T18_UTC, restored.updatedAt());
        assertEquals(1, restored.totalProgrammes());
        assertEquals(1, restored.channelCount());
        assertEquals("Now & Next", restored.programmesFor("cnn.de").get(0).title);
        assertEquals("Line 1\nLine 2", restored.programmesFor("CNN.DE").get(0).description);
        assertEquals(Arrays.asList("CNN HD", "CNN International"), restored.namesFor("cnn.de"));
        assertEquals(Arrays.asList("CNN.DE"), restored.channelIds());

        EpgCache.Data later = EpgCache.read(file, T18_UTC + 30 * 3_600_000L);
        assertEquals(0, later.totalProgrammes());
        file.delete();
        dir.delete();
    }

    @Test
    public void matcherResolvesManualThenIdentifierThenNameThenStream() {
        EpgCache.Data data = new EpgCache.Data();
        data.putNames("sports.1", Collections.singletonList("Sport One"));
        String none = "";

        IptvParser.Channel withId = new IptvParser.Channel("c1", "Anything", "g", "", "u", "c",
                Collections.<String>emptyList(), "sports.1", "", 0, "", "");
        Map<String, String> manual = new HashMap<>();
        assertEquals("sports.1", EpgMatcher.resolveEpgId(withId, data, manual));
        manual.put("c1", "manual.id");
        assertEquals("manual.id", EpgMatcher.resolveEpgId(withId, data, manual));

        IptvParser.Channel byName = new IptvParser.Channel("c2", "Sport One FHD", "g", "", "u", "c");
        assertEquals("sports.1", EpgMatcher.resolveEpgId(byName, data, null));

        IptvParser.Channel xtreamOnly = new IptvParser.Channel("c3", "Unknown", "g", "", "u", "c",
                Collections.<String>emptyList(), "", "4242", 0, "", "");
        assertEquals("stream:4242", EpgMatcher.resolveEpgId(xtreamOnly, data, null));
        assertEquals(none, EpgMatcher.resolveEpgId(
                new IptvParser.Channel("c4", "Unknown", "g", "", "u", "c"), data, null));
    }

    @Test
    public void matcherNormalizesQualityAndBracketNoise() {
        assertEquals("bein1", EpgMatcher.normalize("beIN 1 HD"));
        assertEquals("bein1", EpgMatcher.normalize("BEIN 1 (Backup) FHD"));
        assertEquals("mbc2", EpgMatcher.normalize("mbc 2 4K HEVC"));
        assertEquals("cnn", EpgMatcher.normalize("CNN"));
        assertEquals("", EpgMatcher.normalize("   "));
    }

    @Test
    public void currentAndNextProgrammesAndProgress() {
        List<EpgProgramme> list = Arrays.asList(
                new EpgProgramme("x", "A", "", T18_UTC, T18_UTC + 3_600_000L),
                new EpgProgramme("x", "B", "", T18_UTC + 3_600_000L, T18_UTC + 7_200_000L));
        long now = T18_UTC + 1_800_000L;
        EpgProgramme current = EpgMatcher.current(list, now);
        assertNotNull(current);
        assertEquals("A", current.title);
        assertEquals(0.5f, current.progress(now), 0.001f);
        assertEquals("B", EpgMatcher.next(list, now).title);
        assertNull(EpgMatcher.next(list, T18_UTC + 9_000_000L));
        assertNull(EpgMatcher.current(list, T18_UTC + 9_000_000L));
        assertEquals(T18_UTC + 600_000L, EpgMatcher.shifted(list, 600_000L).get(0).startMillis);
    }

    @Test
    public void catchupOnlyForChannelsThatAdvertiseIt() {
        IptvSource source = new IptvSource("s1", "P", IptvSource.Type.XTREAM,
                "https://provider.example:8080", "user", "pass", false);
        long now = T18_UTC + 5 * 3_600_000L;
        EpgProgramme finished = new EpgProgramme("epg.x", "Show", "", T18_UTC, T18_UTC + 3_600_000L);
        EpgProgramme future = new EpgProgramme("epg.x", "Later", "", now + 3_600_000L,
                now + 7_200_000L);

        IptvParser.Channel archive = new IptvParser.Channel("c1", "News", "g", "", "u", "c",
                Collections.<String>emptyList(), "epg.x", "1234", 3, "", EpgCatchup.TYPE_XTREAM);
        IptvParser.Channel noArchive = new IptvParser.Channel("c2", "News", "g", "", "u", "c",
                Collections.<String>emptyList(), "epg.x", "1234", 0, "", "");

        assertTrue(EpgCatchup.supported(archive));
        assertFalse(EpgCatchup.supported(noArchive));
        assertTrue(EpgCatchup.eligible(archive, finished, now));
        assertFalse(EpgCatchup.eligible(archive, future, now));
        assertFalse(EpgCatchup.eligible(noArchive, finished, now));

        TimeZone utc = TimeZone.getTimeZone("UTC");
        String url = EpgCatchup.url(source, archive, finished, now, 0, utc);
        assertEquals("https://provider.example:8080/timeshift/user/pass/60/2026-12-20:18-00-00/1234.ts",
                url);
        String shifted = EpgCatchup.url(source, archive, finished.shifted(3_600_000L), now,
                3_600_000L, utc);
        assertEquals(url, shifted);
        TimeZone berlin = TimeZone.getTimeZone("Europe/Berlin");
        String local = EpgCatchup.url(source, archive, finished, now, 0, berlin);
        assertTrue(local.contains(":19-00-00/"));
    }

    @Test
    public void catchupBuildsM3uTemplateAndAppendUrls() {
        IptvSource m3u = new IptvSource("s2", "P", IptvSource.Type.M3U,
                "https://provider.example/list.m3u", "", "", false);
        long now = T18_UTC + 5 * 3_600_000L;
        EpgProgramme finished = new EpgProgramme("epg.x", "Show", "", T18_UTC, T18_UTC + 1_800_000L);
        String template = "https://provider.example/archive?channel={name}&start={start}&end={end}"
                + "&utc={utc}&lutc={lutc}&dur={duration}";
        IptvParser.Channel channel = new IptvParser.Channel("m1", "News", "g", "", "https://p/stream",
                "c", Collections.<String>emptyList(), "epg.x", "", 7,
                "https://provider.example/archive?start={start}&end={end}&utc={utc}&lutc={lutc}&dur={duration}",
                "shift");
        String url = EpgCatchup.url(m3u, channel, finished, now, 0, TimeZone.getTimeZone("UTC"));
        assertTrue(url.contains("start=20261220180000"));
        assertTrue(url.contains("end=20261220183000"));
        assertTrue(url.contains("utc=" + (T18_UTC / 1000L)));
        assertTrue(url.contains("lutc=" + (now / 1000L)));
        assertTrue(url.contains("dur=30"));
        assertFalse(EpgCatchup.eligible(channel, finished, now + 8 * 86_400_000L));
        assertTrue(EpgCatchup.eligible(channel, finished.shifted(3_600_000L), now));
        assertTrue(template.length() > 10);

        IptvParser.Channel append = new IptvParser.Channel("m2", "News", "g", "", "https://p/live.m3u8",
                "c", Collections.<String>emptyList(), "epg.x", "", 3, "", "append");
        assertEquals("https://p/live.m3u8?utc=" + (T18_UTC / 1000L) + "&lutc=" + (now / 1000L),
                EpgCatchup.url(m3u, append, finished, now, 0, TimeZone.getTimeZone("UTC")));
        IptvParser.Channel bare = new IptvParser.Channel("m3", "News", "g", "", "https://p/live.m3u8",
                "c", Collections.<String>emptyList(), "epg.x", "", 3, "", "");
        assertFalse(EpgCatchup.supported(bare));
    }

    @Test
    public void m3uCapturesTvgIdAndCatchupAttributes() {
        String playlist = "#EXTM3U\n"
                + "#EXTINF:-1 tvg-ID=\"news.1\" group-title=\"News\" catchup=\"append\" "
                + "catchup-days=\"7\" catchup-source=\"https://a.example/ts?start={start}\",News One\n"
                + "https://media.example/news.m3u8\n"
                + "#EXTINF:-1,Plain\n"
                + "https://media.example/plain.m3u8\n";
        List<IptvParser.Channel> channels = IptvParser.parseM3u(playlist,
                "https://provider.example/list.m3u", "source-1");
        assertEquals(2, channels.size());
        IptvParser.Channel news = channels.get(0);
        assertEquals("news.1", news.epgId);
        assertEquals(7, news.catchupDays);
        assertEquals("append", news.catchupType);
        assertEquals("https://a.example/ts?start={start}", news.catchupSource);
        assertTrue(EpgCatchup.supported(news));
        assertFalse(EpgCatchup.supported(channels.get(1)));
        assertEquals("", channels.get(1).epgId);
        assertEquals("", channels.get(1).catchupType);

        IptvParser.Channel renamed = news.withOverrides("Renamed", null);
        assertEquals("Renamed", renamed.name);
        assertEquals("news.1", renamed.epgId);
        assertEquals(7, renamed.catchupDays);
    }

    @Test
    public void xtreamParserCapturesEpgIdsAndArchive() throws Exception {
        IptvSource source = new IptvSource("source-9", "P", IptvSource.Type.XTREAM,
                "https://provider.example", "user", "pass", false);
        List<IptvParser.Channel> channels = IptvParser.parseXtreamChannels(
                "[{\"stream_id\":7,\"name\":\"With Archive\",\"category_id\":\"1\","
                        + "\"epg_channel_id\":\"arch.1\",\"tv_archive\":1,\"tv_archive_duration\":5},"
                        + "{\"stream_id\":8,\"name\":\"No Archive\",\"category_id\":\"1\","
                        + "\"epg_channel_id\":null,\"tv_archive\":0,\"tv_archive_duration\":0}]",
                source);
        assertEquals(2, channels.size());
        assertEquals("arch.1", channels.get(0).epgId);
        assertEquals("7", channels.get(0).streamId);
        assertEquals(5, channels.get(0).catchupDays);
        assertEquals(EpgCatchup.TYPE_XTREAM, channels.get(0).catchupType);
        assertTrue(EpgCatchup.supported(channels.get(0)));
        assertEquals("", channels.get(1).epgId);
        assertEquals("8", channels.get(1).streamId);
        assertEquals(0, channels.get(1).catchupDays);
        assertFalse(EpgCatchup.supported(channels.get(1)));
    }
}
