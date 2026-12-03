package org.adham.drivdeck;

import static org.junit.Assert.assertEquals;

import org.junit.Test;

import java.util.Locale;

public class LanguageManagerTest {
    @Test
    public void resolvesSupportedSystemLanguages() {
        assertEquals("ar", LanguageManager.resolveLanguage(Locale.forLanguageTag("ar-EG")));
        assertEquals("de", LanguageManager.resolveLanguage(Locale.GERMANY));
        assertEquals("en", LanguageManager.resolveLanguage(Locale.US));
    }

    @Test
    public void exposesTheThreeLanguageChoices() {
        assertEquals("ar", LanguageManager.languageAt(0));
        assertEquals("en", LanguageManager.languageAt(1));
        assertEquals("de", LanguageManager.languageAt(2));
    }
}
