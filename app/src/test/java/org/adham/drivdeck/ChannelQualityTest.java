package org.adham.drivdeck;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertTrue;

import org.junit.Test;

public class ChannelQualityTest {
    @Test
    public void detectsCommonQualitySuffixes() {
        ChannelQuality.Parsed hd = ChannelQuality.parse("beIN 1 HD");
        assertEquals("beIN 1", hd.baseName);
        assertEquals("bein 1", hd.key);
        assertEquals(ChannelQuality.Tier.HD, hd.tier);
        assertEquals("HD", hd.label);
        assertTrue(hd.grouped());

        ChannelQuality.Parsed fhd = ChannelQuality.parse("MBC 2 FHD");
        assertEquals("MBC 2", fhd.baseName);
        assertEquals(ChannelQuality.Tier.FHD, fhd.tier);

        ChannelQuality.Parsed uhd = ChannelQuality.parse("SSC 1 4K HEVC");
        assertEquals("SSC 1", uhd.baseName);
        assertEquals(ChannelQuality.Tier.UHD, uhd.tier);
        assertEquals("4K HEVC", uhd.label);

        ChannelQuality.Parsed full = ChannelQuality.parse("Netflix FULL HD");
        assertEquals("Netflix", full.baseName);
        assertEquals(ChannelQuality.Tier.FHD, full.tier);
    }

    @Test
    public void detectsFpsAndCodecTokens() {
        ChannelQuality.Parsed fps = ChannelQuality.parse("News 50 FPS");
        assertEquals("News", fps.baseName);
        assertEquals("50FPS", fps.label);
        assertEquals(ChannelQuality.Tier.UNKNOWN, fps.tier);

        ChannelQuality.Parsed codec = ChannelQuality.parse("News H.265");
        assertEquals("News", codec.baseName);
        assertEquals("HEVC", codec.label);

        ChannelQuality.Parsed avc = ChannelQuality.parse("News 60FPS AVC");
        assertEquals("News", avc.baseName);
        assertEquals("H.264 60FPS", avc.label);

        ChannelQuality.Parsed p = ChannelQuality.parse("SSC 1 1080p");
        assertEquals("SSC 1", p.baseName);
        assertEquals(ChannelQuality.Tier.FHD, p.tier);
    }

    @Test
    public void bracketedTokensAreHandled() {
        ChannelQuality.Parsed p = ChannelQuality.parse("beIN 1 (HD)");
        assertEquals("beIN 1", p.baseName);
        assertEquals(ChannelQuality.Tier.HD, p.tier);

        ChannelQuality.Parsed q = ChannelQuality.parse("beIN 1 [1080p]");
        assertEquals("beIN 1", q.baseName);
        assertEquals(ChannelQuality.Tier.FHD, q.tier);
    }

    @Test
    public void conservativeOnNonQualityNames() {
        assertFalse(ChannelQuality.parse("beIN Sports News").grouped());
        assertFalse(ChannelQuality.parse("Kids Cartoon").grouped());
        assertEquals("", ChannelQuality.parse("HD").key);
        assertEquals("", ChannelQuality.parse("4K").key);
        assertEquals("", ChannelQuality.parse("").key);
        assertEquals("", ChannelQuality.parse(null).key);
        // Trailing numbers after a token are not stripped, so the name stays ungrouped.
        assertFalse(ChannelQuality.parse("beIN HD 1").grouped());
    }

    @Test
    public void numbersAndRegionsStayInKey() {
        assertEquals(ChannelQuality.parse("beIN 1 HD").key, ChannelQuality.parse("beIN 1 SD").key);
        assertEquals(ChannelQuality.parse("beIN Sports 1 HD").key,
                ChannelQuality.parse("beIN Sports 1 FHD").key);
        assertFalse(ChannelQuality.parse("beIN 1 HD").key
                .equals(ChannelQuality.parse("beIN 2 HD").key));
        assertEquals("mbc drama", ChannelQuality.parse("MBC Drama HD").key);
    }

    @Test
    public void tierPreferencesAndRanking() {
        assertEquals(ChannelQuality.Tier.HD, ChannelQuality.tierForPreference("hd"));
        assertEquals(ChannelQuality.Tier.UHD, ChannelQuality.tierForPreference("4K"));
        assertEquals(ChannelQuality.Tier.FHD, ChannelQuality.tierForPreference("fhd"));
        assertEquals(null, ChannelQuality.tierForPreference("auto"));
        assertEquals(null, ChannelQuality.tierForPreference("default"));
        assertTrue(ChannelQuality.rank(ChannelQuality.Tier.UHD) > ChannelQuality.rank(ChannelQuality.Tier.FHD));
        assertTrue(ChannelQuality.rank(ChannelQuality.Tier.FHD) > ChannelQuality.rank(ChannelQuality.Tier.HD));
        assertTrue(ChannelQuality.rank(ChannelQuality.Tier.HD) > ChannelQuality.rank(ChannelQuality.Tier.SD));
        assertTrue(ChannelQuality.rank(ChannelQuality.Tier.SD) > ChannelQuality.rank(ChannelQuality.Tier.UNKNOWN));
    }
}
