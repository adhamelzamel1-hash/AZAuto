package org.adham.drivdeck;

import android.app.Activity;
import android.content.Intent;
import android.net.Uri;
import android.os.Bundle;
import android.view.ViewGroup;
import android.widget.Button;
import android.widget.EditText;
import android.widget.LinearLayout;
import android.widget.ScrollView;
import android.widget.TextView;
import android.widget.Toast;

import java.util.Locale;
import java.util.regex.Pattern;

public final class YouTubeActivity extends Activity {
    private static final Pattern VIDEO_ID = Pattern.compile("[A-Za-z0-9_-]{11}");

    private EditText videoInput;
    private TextView status;

    @Override
    protected void onCreate(Bundle savedInstanceState) {
        super.onCreate(savedInstanceState);
        ScrollView scroll = new ScrollView(this);
        scroll.setBackgroundColor(getColor(R.color.deck_background));
        scroll.setClipToPadding(false);
        scroll.setPadding(0, 0, 0, UiKit.dp(this, 24));
        LinearLayout root = new LinearLayout(this);
        root.setOrientation(LinearLayout.VERTICAL);
        int padding = UiKit.dp(this, 16);
        root.setPadding(padding, padding, padding, padding);
        scroll.addView(root, new ScrollView.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT));

        root.addView(UiKit.eyebrow(this, "AZAUTO"));
        root.addView(UiKit.title(this, getString(R.string.youtube_title)));
        TextView note = UiKit.muted(this, getString(R.string.youtube_note));
        note.setPadding(0, 0, 0, UiKit.dp(this, 16));
        root.addView(note, UiKit.fullWidth(this));

        LinearLayout linkCard = UiKit.card(this);
        linkCard.addView(UiKit.section(this, getString(R.string.youtube_official_player)));
        videoInput = UiKit.input(this, getString(R.string.youtube_link_hint), false);
        linkCard.addView(videoInput, UiKit.fullWidth(this));

        Button play = UiKit.button(this, getString(R.string.youtube_play_car),
                UiKit.ButtonStyle.PRIMARY);
        play.setOnClickListener(v -> playOnCar());
        linkCard.addView(play, UiKit.fullWidth(this, 52));

        Button openYouTube = UiKit.button(this, getString(R.string.youtube_open_app),
                UiKit.ButtonStyle.SECONDARY);
        openYouTube.setOnClickListener(v -> startActivity(new Intent(Intent.ACTION_VIEW,
                Uri.parse("https://www.youtube.com"))));
        linkCard.addView(openYouTube, UiKit.fullWidth(this));
        root.addView(linkCard);

        LinearLayout statusCard = UiKit.card(this);
        status = UiKit.status(this, "");
        status.setMinHeight(UiKit.dp(this, 28));
        statusCard.addView(status, UiKit.fullWidth(this));
        root.addView(statusCard);
        setContentView(scroll);
        UiKit.applySystemBarInsets(scroll);
    }

    private void playOnCar() {
        String value = videoInput.getText().toString().trim();
        String videoId = parseVideoId(value);
        if (videoId == null) {
            status.setText(R.string.youtube_invalid_link);
            return;
        }
        if (!CarConnectionState.isConnected(this)) {
            status.setText(R.string.car_not_connected_message);
            return;
        }
        CarSessionState.playYouTube(videoId, getString(R.string.youtube_title));
        new YouTubeHistory(this).record(videoId, getString(R.string.youtube_title));
        CarSessionState.lastCarMessage = getString(R.string.youtube_car_opened);
        Toast.makeText(this, R.string.youtube_started, Toast.LENGTH_SHORT).show();
        finish();
    }

    static String parseVideoId(String value) {
        if (value == null) {
            return null;
        }
        String candidate = value.trim();
        if (VIDEO_ID.matcher(candidate).matches()) {
            return candidate;
        }
        try {
            Uri uri = Uri.parse(candidate);
            String host = uri.getHost();
            if (host == null) {
                return null;
            }
            host = host.toLowerCase(Locale.US);
            if (host.equals("youtu.be")) {
                return validId(uri.getPathSegments().isEmpty()
                        ? "" : uri.getPathSegments().get(0));
            }
            if (host.equals("www.youtube.com") || host.equals("youtube.com")
                    || host.equals("m.youtube.com") || host.equals("music.youtube.com")) {
                String queryId = uri.getQueryParameter("v");
                if (queryId != null) {
                    return validId(queryId);
                }
                if (!uri.getPathSegments().isEmpty()) {
                    String first = uri.getPathSegments().get(0);
                    if (first.equals("shorts") || first.equals("embed")
                            || first.equals("live") || first.equals("v")) {
                        return uri.getPathSegments().size() > 1
                                ? validId(uri.getPathSegments().get(1)) : null;
                    }
                }
            }
        } catch (Exception ignored) {
            return null;
        }
        return null;
    }

    private static String validId(String value) {
        return value != null && VIDEO_ID.matcher(value).matches() ? value : null;
    }

}
