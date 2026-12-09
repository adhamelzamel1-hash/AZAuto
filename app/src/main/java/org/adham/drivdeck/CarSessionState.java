package org.adham.drivdeck;

public final class CarSessionState {
    public static final String YOUTUBE_NO_INTERNET = "no_internet";
    public static volatile boolean carVisible;
    public static volatile boolean serviceBound;
    public static volatile int connectionGeneration;
    public static volatile int carTaps;
    public static volatile boolean showPlayer;
    public static volatile String lastCarMessage = "Not connected";
    public static volatile boolean youtubeActive;
    public static volatile String youtubeVideoId = "";
    public static volatile String youtubeTitle = "YouTube";
    public static volatile String youtubeListId = "";
    public static volatile int youtubeRequestGeneration;
    public static volatile int youtubeState = -1;
    public static volatile long youtubePositionMs;
    public static volatile long youtubeDurationMs;
    public static volatile String youtubeError = "";
    public static volatile String youtubeCommand = "";
    public static volatile int youtubeCommandGeneration;

    public static void commandYouTube(String command) {
        youtubeCommand = command;
        youtubeCommandGeneration++;
    }

    public static void playYouTube(String videoId, String title) {
        playYouTube(videoId, title, "");
    }

    public static void playYouTube(String videoId, String title, String listId) {
        youtubeVideoId = videoId;
        youtubeTitle = title == null || title.isEmpty() ? "YouTube" : title;
        youtubeListId = listId == null ? "" : listId;
        youtubePositionMs = 0;
        youtubeDurationMs = 0;
        youtubeState = -1;
        youtubeError = "";
        youtubeActive = true;
        youtubeRequestGeneration++;
        showPlayer = true;
    }

    private CarSessionState() {
    }
}
