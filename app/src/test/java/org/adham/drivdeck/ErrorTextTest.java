package org.adham.drivdeck;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertTrue;

import org.junit.Test;

/**
 * The reason a load failed is worth showing. The address it failed on, which holds the login the
 * user typed, is not — so a message has to leave with its credentials and keep its meaning.
 */
public final class ErrorTextTest {

    private static final String PROVIDER =
            "http://mystuff.example:8080/get.php?username=ada&password=s3cr3t&type=m3u_plus";

    @Test
    public void a_provider_address_keeps_its_host_and_loses_its_login() {
        String shown = ErrorText.sanitize("Failed to connect to " + PROVIDER);
        assertEquals("Failed to connect to mystuff.example:8080", shown);
    }

    @Test
    public void a_password_written_on_its_own_is_covered_too() {
        String shown = ErrorText.sanitize("handshake rejected password=hunter2 for user ada");
        assertFalse(shown.contains("hunter2"));
        assertTrue(shown.contains("password=***"));
    }

    @Test
    public void an_authorization_header_never_shows_its_token() {
        String shown = ErrorText.sanitize("server said 401 Authorization: Bearer abc.def.ghi");
        assertFalse(shown.contains("abc.def.ghi"));
    }

    @Test
    public void a_message_with_nothing_to_hide_arrives_unchanged() {
        assertEquals("Unable to resolve host", ErrorText.sanitize("Unable to resolve host"));
        assertEquals("Invalid playlist", ErrorText.sanitize("Invalid playlist"));
    }

    @Test
    public void a_local_path_is_not_mistaken_for_a_login() {
        assertEquals("file:///storage/emulated/0/Movies/roadtrip.mp4",
                ErrorText.sanitize("file:///storage/emulated/0/Movies/roadtrip.mp4"));
    }

    @Test
    public void an_exception_that_says_nothing_is_still_named() {
        assertEquals("IllegalStateException", ErrorText.of(new IllegalStateException()));
        assertEquals("SocketTimeoutException",
                ErrorText.of(new java.net.SocketTimeoutException("")));
    }

    @Test
    public void an_exception_that_names_a_url_says_where_without_saying_who() {
        assertEquals("Connect to mystuff.example:8080 failed",
                ErrorText.of(new java.net.ConnectException("Connect to " + PROVIDER + " failed")));
    }

    @Test
    public void a_header_dump_is_cut_to_what_a_label_can_hold() {
        StringBuilder longMessage = new StringBuilder("HTTP 500 ");
        for (int i = 0; i < 400; i++) {
            longMessage.append('x');
        }
        String shown = ErrorText.sanitize(longMessage.toString());
        assertEquals(ErrorText.MAX_LENGTH, shown.length());
        assertTrue(shown.endsWith("..."));
    }

    @Test
    public void a_dump_with_line_breaks_still_fits_one_line() {
        assertEquals("Server error: bad gateway",
                ErrorText.sanitize("Server error:\n\n  bad\tgateway  "));
    }

    @Test
    public void nothing_to_show_stays_nothing() {
        assertEquals("", ErrorText.of(null));
        assertEquals("", ErrorText.sanitize(null));
    }
}
