package org.adham.drivdeck;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertTrue;

import org.junit.Test;

public final class ProviderUrlParserTest {
    @Test
    public void xtreamPlayerApiLinkSplitsBaseAndCredentials() {
        ProviderUrlParser.Result result = ProviderUrlParser.parse(
                "https://provider.example:8443/player_api.php?username=my%40user&password=p%26ss");
        assertEquals(ProviderUrlParser.Kind.XTREAM, result.kind);
        assertEquals("https://provider.example:8443", result.url);
        assertEquals("my@user", result.username);
        assertEquals("p&ss", result.password);
        assertEquals("provider.example", result.host);
        assertEquals("8443", result.port);
        assertTrue(result.recognized());
        assertTrue(result.hasCredentials());
        assertEquals(IptvSource.Type.XTREAM, result.sourceType());
    }

    @Test
    public void m3uPlusGetLinkYieldsXtreamServerWithOutputFormat() {
        ProviderUrlParser.Result result = ProviderUrlParser.parse(
                "http://host.example:8080/get.php?username=u1&password=p1&type=m3u_plus&output=ts");
        assertEquals(ProviderUrlParser.Kind.XTREAM, result.kind);
        assertEquals("http://host.example:8080", result.url);
        assertEquals("u1", result.username);
        assertEquals("p1", result.password);
        assertEquals("m3u_plus", result.format);
    }

    @Test
    public void playerApiWithOutputQueryUsesOutputAsFormat() {
        ProviderUrlParser.Result result = ProviderUrlParser.parse(
                "https://host.example/player_api.php?username=u&password=p&output=m3u8");
        assertEquals(ProviderUrlParser.Kind.XTREAM, result.kind);
        assertEquals("m3u8", result.format);
        assertEquals("", result.port);
    }

    @Test
    public void streamPathLinkExtractsDecodedPathCredentialsAndExtension() {
        ProviderUrlParser.Result result = ProviderUrlParser.parse(
                "https://host.example:25461/live/User%40x/Pass%231/12345.m3u8");
        assertEquals(ProviderUrlParser.Kind.XTREAM, result.kind);
        assertEquals("https://host.example:25461", result.url);
        assertEquals("User@x", result.username);
        assertEquals("Pass#1", result.password);
        assertEquals("m3u8", result.format);
    }

    @Test
    public void moviePathLinkIsAlsoRecognized() {
        ProviderUrlParser.Result result = ProviderUrlParser.parse(
                "http://host.example/movie/demo/demo/99.mkv");
        assertEquals(ProviderUrlParser.Kind.XTREAM, result.kind);
        assertEquals("http://host.example", result.url);
        assertEquals("demo", result.username);
        assertEquals("demo", result.password);
        assertEquals("mkv", result.format);
    }

    @Test
    public void plainM3uLinkKeepsFullUrl() {
        ProviderUrlParser.Result result = ProviderUrlParser.parse(
                "https://host.example/list.m3u");
        assertEquals(ProviderUrlParser.Kind.M3U, result.kind);
        assertEquals("https://host.example/list.m3u", result.url);
        assertFalse(result.hasCredentials());
        assertEquals(IptvSource.Type.M3U, result.sourceType());
    }

    @Test
    public void m3uLinkWithTokenQueryKeepsQueryInUrl() {
        ProviderUrlParser.Result result = ProviderUrlParser.parse(
                "https://host.example/iptv/playlist.m3u?token=abc123");
        assertEquals(ProviderUrlParser.Kind.M3U, result.kind);
        assertEquals("https://host.example/iptv/playlist.m3u?token=abc123", result.url);
    }

    @Test
    public void bareServerAndPortIsServerKindWithHttpPrefix() {
        ProviderUrlParser.Result result = ProviderUrlParser.parse("Host.Example:8080");
        assertEquals(ProviderUrlParser.Kind.SERVER, result.kind);
        assertEquals("http://host.example:8080", result.url);
        assertEquals("", result.username);
        assertEquals("8080", result.port);
    }

    @Test
    public void serverWithUserAndPasswordPathBecomesXtream() {
        ProviderUrlParser.Result result = ProviderUrlParser.parse(
                "http://host.example:8080/user1/pass1");
        assertEquals(ProviderUrlParser.Kind.XTREAM, result.kind);
        assertEquals("http://host.example:8080", result.url);
        assertEquals("user1", result.username);
        assertEquals("pass1", result.password);
    }

    @Test
    public void quotedInputAndWhitespaceAreTrimmed() {
        ProviderUrlParser.Result result = ProviderUrlParser.parse(
                "  \"https://host.example/player_api.php?username=u&password=p\"  ");
        assertEquals(ProviderUrlParser.Kind.XTREAM, result.kind);
        assertEquals("u", result.username);
    }

    @Test
    public void schemeAndHostAreLowercased() {
        ProviderUrlParser.Result result = ProviderUrlParser.parse(
                "HTTPS://Host.Example.com/get.php?username=u&password=p");
        assertEquals("https://host.example.com", result.url);
        assertEquals("host.example.com", result.host);
    }

    @Test
    public void invalidInputsAreNotRecognized() {
        assertFalse(ProviderUrlParser.parse(null).recognized());
        assertFalse(ProviderUrlParser.parse("").recognized());
        assertFalse(ProviderUrlParser.parse("   ").recognized());
        assertFalse(ProviderUrlParser.parse("ftp://host.example/list.m3u").recognized());
        assertFalse(ProviderUrlParser.parse("://:").recognized());
    }

    @Test
    public void safeDisplayDropsCredentialsAndQuery() {
        assertEquals("https://host.example:8080/player_api.php",
                ProviderUrlParser.safeDisplay(
                        "https://host.example:8080/player_api.php?username=u&password=secret"));
        assertEquals("https://host.example/live/u/p/1.ts",
                ProviderUrlParser.safeDisplay("https://host.example/live/u/p/1.ts"));
        assertEquals("", ProviderUrlParser.safeDisplay("not a url"));
        assertEquals("", ProviderUrlParser.safeDisplay(null));
    }
}
