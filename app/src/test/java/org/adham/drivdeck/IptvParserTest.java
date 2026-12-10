package org.adham.drivdeck;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertNull;
import static org.junit.Assert.assertThrows;
import static org.junit.Assert.assertTrue;

import org.junit.Test;

import java.util.List;

public class IptvParserTest {
    @Test
    public void parsesM3uAttributesAndRelativeUrls() {
        String playlist = "#EXTM3U\n"
                + "#EXTINF:-1 tvg-id=\"news-1\" tvg-logo=\"https://img.example/logo.png\" "
                + "group-title=\"News\",Example News\n"
                + "streams/news.m3u8\n"
                + "#EXTINF:-1 group-title=\"Sports\",Example Sports\n"
                + "https://media.example/sports.ts\n";
        List<IptvParser.Channel> channels = IptvParser.parseM3u(
                playlist, "https://provider.example/list.m3u", "source-1");
        assertEquals(2, channels.size());
        assertEquals("Example News", channels.get(0).name);
        assertEquals("News", channels.get(0).group);
        assertEquals("https://img.example/logo.png", channels.get(0).logo);
        assertEquals("https://provider.example/streams/news.m3u8", channels.get(0).uri);
        assertEquals("Sports", channels.get(1).group);
        assertTrue(channels.get(0).id.startsWith("source-1-"));
    }

    @Test
    public void parsesXtreamCategories() throws Exception {
        List<IptvParser.Category> categories = IptvParser.parseXtreamCategories(
                "[{\"category_id\":\"7\",\"category_name\":\"News\"},"
                        + "{\"category_id\":\"8\",\"category_name\":\"Sports\"}]");
        assertEquals(2, categories.size());
        assertEquals("7", categories.get(0).id);
        assertEquals("News", categories.get(0).name);
    }

    @Test
    public void buildsEncodedXtreamLiveUrl() throws Exception {
        IptvSource source = new IptvSource("source-2", "Provider", IptvSource.Type.XTREAM,
                "https://provider.example/xtream", "user name", "p@ss", false);
        List<IptvParser.Channel> channels = IptvParser.parseXtreamChannels(
                "[{\"stream_id\":42,\"name\":\"Example Live\",\"category_id\":\"7\","
                        + "\"stream_icon\":\"https://img.example/live.png\"}]", source);
        assertEquals(1, channels.size());
        assertEquals("Example Live", channels.get(0).name);
        assertEquals("7", channels.get(0).categoryId);
        assertEquals("https://provider.example/xtream/live/user%20name/p%40ss/42.m3u8",
                channels.get(0).uri);
    }

    @Test
    public void blocksHttpStreamsUnlessSourceOptsIn() {
        String playlist = "#EXTM3U\n#EXTINF:-1,Insecure\nhttp://media.example/live.m3u8\n";
        assertThrows(IllegalArgumentException.class, () -> IptvParser.parseM3u(
                playlist, "https://provider.example/list.m3u", "source-5", false));
        assertEquals(1, IptvParser.parseM3u(
                playlist, "https://provider.example/list.m3u", "source-5", true).size());
    }

    @Test
    public void parsesXtreamVodAndBuildsMovieUrl() throws Exception {
        IptvSource source = new IptvSource("source-3", "Provider", IptvSource.Type.XTREAM,
                "https://provider.example/", "user", "pass", false);
        List<IptvParser.Video> videos = IptvParser.parseXtreamVod(
                "[{\"stream_id\":99,\"name\":\"Example Movie\",\"category_id\":\"4\","
                        + "\"container_extension\":\"mkv\",\"plot\":\"A test movie\"}]", source);
        assertEquals(1, videos.size());
        assertEquals("Example Movie", videos.get(0).name);
        assertEquals("4", videos.get(0).categoryId);
        assertEquals("https://provider.example/movie/user/pass/99.mkv", videos.get(0).uri);
    }

    @Test
    public void parsesXtreamSeriesAndEpisodeShapes() throws Exception {
        IptvSource source = new IptvSource("source-4", "Provider", IptvSource.Type.XTREAM,
                "https://provider.example", "user", "pass", false);
        List<IptvParser.Series> series = IptvParser.parseXtreamSeries(
                "[{\"series_id\":12,\"name\":\"Example Series\",\"category_id\":\"5\"}]",
                source);
        assertEquals(1, series.size());
        assertEquals("12", series.get(0).providerId);

        List<IptvParser.Episode> arrayEpisodes = IptvParser.parseXtreamEpisodes(
                "{\"episodes\":[{\"id\":\"101\",\"episode_num\":\"2\",\"season\":1,"
                        + "\"title\":\"Second\",\"container_extension\":\"mp4\"}]}",
                source, "12");
        assertEquals(1, arrayEpisodes.size());
        assertEquals("Second", arrayEpisodes.get(0).title);
        assertEquals(1, arrayEpisodes.get(0).season);
        assertEquals(2, arrayEpisodes.get(0).number);
        assertEquals("https://provider.example/series/user/pass/101.mp4",
                arrayEpisodes.get(0).uri);

        List<IptvParser.Episode> seasonEpisodes = IptvParser.parseXtreamEpisodes(
                "{\"episodes\":{\"3\":[{\"id\":\"202\",\"episode_num\":\"1\","
                        + "\"title\":\"Season premiere\",\"container_extension\":\"mp4\"}]}}",
                source, "12");
        assertEquals(1, seasonEpisodes.size());
        assertEquals(3, seasonEpisodes.get(0).season);
    }

    @Test
    public void favouriteJsonRoundTripKeepsPlaybackData() throws Exception {
        IptvRepository.Favourite favourite = new IptvRepository.Favourite("source-1",
                "Provider", "media-1", "Example Movie", "Movie",
                "https://provider.example/movie.mp4");
        IptvRepository.Favourite restored = IptvRepository.Favourite.fromJson(
                favourite.toJson());
        assertEquals(favourite.key(), restored.key());
        assertEquals(favourite.uri, restored.uri);
        assertEquals(favourite.title, restored.title);
    }

    @Test
    public void downloadJsonRoundTripAndDirectVideoPolicy() throws Exception {
        IptvRepository.DownloadItem download = new IptvRepository.DownloadItem(7L,
                "source-1", "media-1", "Example Movie", "Movie", "/data/movie.mp4",
                "video/mp4");
        IptvRepository.DownloadItem restored = IptvRepository.DownloadItem.fromJson(
                download.toJson());
        assertEquals(7L, restored.downloadId);
        assertEquals(download.filePath, restored.filePath);
        assertEquals("mp4", OfflineDownloads.extension(
                "https://provider.example/movie.mp4?token=abc"));
        assertEquals("mkv", OfflineDownloads.extension("https://provider.example/movie.mkv"));
        assertNull(OfflineDownloads.extension("https://provider.example/live.m3u8"));
    }
}
