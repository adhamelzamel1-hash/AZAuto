package org.adham.drivdeck;

import android.app.Activity;
import android.content.Context;
import android.content.Intent;
import android.content.SharedPreferences;
import android.net.Uri;
import android.os.Handler;
import android.os.Looper;
import android.util.Base64;

import org.json.JSONObject;

import java.io.BufferedReader;
import java.io.IOException;
import java.io.InputStream;
import java.io.InputStreamReader;
import java.io.OutputStream;
import java.net.HttpURLConnection;
import java.net.InetAddress;
import java.net.ServerSocket;
import java.net.Socket;
import java.net.URL;
import java.net.URLEncoder;
import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.security.SecureRandom;

final class YouTubeAuth {
    interface Listener {
        void onResult(boolean success, String message);
    }

    private static final String PREFS = "youtube_auth";
    private static final String KEY_CLIENT_ID = "client_id";
    private static final String KEY_TOKENS = "tokens";
    private static final String KEY_CHANNEL = "channel_title";
    private static final String AUTH_ENDPOINT = "https://accounts.google.com/o/oauth2/v2/auth";
    private static final String TOKEN_ENDPOINT = "https://oauth2.googleapis.com/token";
    private static final String REDIRECT_PATH = "/oauth2redirect";
    private static final long LOGIN_TIMEOUT_MS = 180_000;
    private static final String SCOPE = "https://www.googleapis.com/auth/youtube.readonly";

    private final Context context;
    private final SecureStore secureStore = new SecureStore("drivedeck_youtube_v1");
    private final Handler mainHandler = new Handler(Looper.getMainLooper());
    private volatile ServerSocket server;

    YouTubeAuth(Context context) {
        this.context = context.getApplicationContext();
    }

    private SharedPreferences prefs() {
        return context.getSharedPreferences(PREFS, Context.MODE_PRIVATE);
    }

    String clientId() {
        return prefs().getString(KEY_CLIENT_ID, "");
    }

    void setClientId(String value) {
        prefs().edit().putString(KEY_CLIENT_ID, value.trim()).apply();
    }

    String channelTitle() {
        return prefs().getString(KEY_CHANNEL, "");
    }

    boolean isSignedIn() {
        JSONObject tokens = tokenJson();
        return tokens != null && !tokens.optString("refresh_token", "").isEmpty();
    }

    void signOut() {
        prefs().edit().remove(KEY_TOKENS).remove(KEY_CHANNEL).apply();
    }

    void signIn(Activity activity, Listener listener) {
        String clientId = clientId();
        if (!clientId.endsWith(".apps.googleusercontent.com")) {
            listener.onResult(false, context.getString(R.string.youtube_client_id_invalid));
            return;
        }
        new Thread(() -> runLogin(activity, clientId, listener), "YouTubeLogin").start();
    }

    void cancel() {
        ServerSocket current = server;
        server = null;
        if (current != null) {
            try {
                current.close();
            } catch (IOException ignored) {
            }
        }
    }

    String accessToken() throws Exception {
        JSONObject tokens = tokenJson();
        if (tokens == null) {
            throw new YouTubeData.AuthExpiredException();
        }
        long expiresAt = tokens.optLong("expires_at", 0);
        if (expiresAt - System.currentTimeMillis() > 60_000) {
            String access = tokens.optString("access_token", "");
            if (!access.isEmpty()) {
                return access;
            }
        }
        String refresh = tokens.optString("refresh_token", "");
        if (refresh.isEmpty()) {
            throw new YouTubeData.AuthExpiredException();
        }
        JSONObject response = postForm(TOKEN_ENDPOINT, new String[][]{
                {"client_id", clientId()},
                {"grant_type", "refresh_token"},
                {"refresh_token", refresh}});
        if (response.has("error")) {
            String error = response.optString("error", "");
            if ("invalid_grant".equals(error) || "invalid_client".equals(error)) {
                throw new YouTubeData.AuthExpiredException();
            }
            throw new IOException("Token refresh failed: " + error);
        }
        String access = response.optString("access_token", "");
        if (access.isEmpty()) {
            throw new YouTubeData.AuthExpiredException();
        }
        tokens.put("access_token", access);
        tokens.put("expires_at", System.currentTimeMillis()
                + response.optLong("expires_in", 3600) * 1000L);
        storeTokens(tokens);
        return access;
    }

    private void runLogin(Activity activity, String clientId, Listener listener) {
        ServerSocket socket;
        try {
            socket = new ServerSocket(0, 1, InetAddress.getByName("127.0.0.1"));
            socket.setSoTimeout((int) LOGIN_TIMEOUT_MS);
        } catch (Exception error) {
            listener.onResult(false, error.getMessage());
            return;
        }
        server = socket;
        try {
            SecureRandom random = new SecureRandom();
            String verifier = base64Url(randomBytes(random, 48));
            String challenge = base64Url(MessageDigest.getInstance("SHA-256")
                    .digest(verifier.getBytes(StandardCharsets.US_ASCII)));
            String state = base64Url(randomBytes(random, 24));
            String redirect = "http://127.0.0.1:" + socket.getLocalPort() + REDIRECT_PATH;
            String authUrl = AUTH_ENDPOINT
                    + "?client_id=" + encode(clientId)
                    + "&redirect_uri=" + encode(redirect)
                    + "&response_type=code"
                    + "&scope=" + encode(SCOPE)
                    + "&access_type=offline"
                    + "&include_granted_scopes=true"
                    + "&code_challenge=" + challenge
                    + "&code_challenge_method=S256"
                    + "&state=" + state;

            mainHandler.post(() -> {
                try {
                    activity.startActivity(new Intent(Intent.ACTION_VIEW, Uri.parse(authUrl)));
                } catch (Exception error) {
                    cancel();
                }
            });

            String code = null;
            String errorCode = null;
            String returnedState = null;
            try (Socket client = socket.accept()) {
                client.setSoTimeout(10_000);
                BufferedReader reader = new BufferedReader(new InputStreamReader(
                        client.getInputStream(), StandardCharsets.US_ASCII));
                String requestLine = reader.readLine();
                if (requestLine != null && requestLine.startsWith("GET ")) {
                    int end = requestLine.indexOf(' ', 4);
                    String target = end > 0 ? requestLine.substring(4, end) : "";
                    Uri callback = Uri.parse("http://127.0.0.1" + target);
                    code = callback.getQueryParameter("code");
                    errorCode = callback.getQueryParameter("error");
                    returnedState = callback.getQueryParameter("state");
                }
                respondAndClose(client);
            }
            if (errorCode != null) {
                listener.onResult(false, "access_denied".equals(errorCode)
                        ? context.getString(R.string.youtube_login_cancelled)
                        : errorCode);
                return;
            }
            if (code == null || !code.matches("[\\w./-]+")) {
                listener.onResult(false, context.getString(R.string.youtube_login_failed,
                        "missing authorization code"));
                return;
            }
            if (returnedState == null || !returnedState.equals(state)) {
                listener.onResult(false, context.getString(R.string.youtube_login_failed,
                        "state mismatch"));
                return;
            }
            JSONObject response = postForm(TOKEN_ENDPOINT, new String[][]{
                    {"client_id", clientId},
                    {"grant_type", "authorization_code"},
                    {"code", code},
                    {"code_verifier", verifier},
                    {"redirect_uri", redirect}});
            if (response.has("error")) {
                listener.onResult(false, context.getString(R.string.youtube_login_failed,
                        response.optString("error", "unknown")));
                return;
            }
            String access = response.optString("access_token", "");
            String refresh = response.optString("refresh_token", "");
            if (access.isEmpty() || refresh.isEmpty()) {
                listener.onResult(false, context.getString(R.string.youtube_login_failed,
                        "no tokens returned"));
                return;
            }
            JSONObject tokens = new JSONObject();
            tokens.put("access_token", access);
            tokens.put("refresh_token", refresh);
            tokens.put("expires_at", System.currentTimeMillis()
                    + response.optLong("expires_in", 3600) * 1000L);
            storeTokens(tokens);
            String channel = fetchChannelTitle(access);
            if (!channel.isEmpty()) {
                prefs().edit().putString(KEY_CHANNEL, channel).apply();
            }
            listener.onResult(true, channel);
        } catch (java.net.SocketTimeoutException timeout) {
            listener.onResult(false, context.getString(R.string.youtube_login_timeout));
        } catch (Exception error) {
            listener.onResult(false, context.getString(R.string.youtube_login_failed,
                    String.valueOf(error.getMessage())));
        } finally {
            cancel();
        }
    }

    private static void respondAndClose(Socket client) {
        try {
            String body = "<!DOCTYPE html><html><head><meta charset=\"utf-8\"/>"
                    + "<title>AZAuto</title></head><body style=\"background:#0B1324;"
                    + "color:#E2E8F0;font-family:sans-serif;text-align:center;"
                    + "padding-top:80px\"><h2 style=\"color:#00D2FF\">AZAuto</h2>"
                    + "<p>You can return to the app now.</p>"
                    + "<p dir=\"rtl\">يمكنك الرجوع للتطبيق الآن.</p></body></html>";
            byte[] payload = body.getBytes(StandardCharsets.UTF_8);
            String header = "HTTP/1.1 200 OK\r\n"
                    + "Content-Type: text/html; charset=utf-8\r\n"
                    + "Content-Length: " + payload.length + "\r\n"
                    + "Connection: close\r\n\r\n";
            OutputStream out = client.getOutputStream();
            out.write(header.getBytes(StandardCharsets.US_ASCII));
            out.write(payload);
            out.flush();
        } catch (Exception ignored) {
        }
    }

    private String fetchChannelTitle(String accessToken) {
        try {
            JSONObject json = YouTubeData.getJson(
                    "https://www.googleapis.com/youtube/v3/channels?part=snippet&mine=true",
                    accessToken);
            org.json.JSONArray items = json.optJSONArray("items");
            if (items != null && items.length() > 0) {
                return items.getJSONObject(0).optJSONObject("snippet")
                        .optString("title", "");
            }
        } catch (Exception ignored) {
        }
        return "";
    }

    private JSONObject tokenJson() {
        String raw = prefs().getString(KEY_TOKENS, "");
        if (raw.isEmpty()) {
            return null;
        }
        try {
            return new JSONObject(secureStore.decrypt(raw));
        } catch (Exception ignored) {
            return null;
        }
    }

    private void storeTokens(JSONObject tokens) throws Exception {
        prefs().edit().putString(KEY_TOKENS, secureStore.encrypt(tokens.toString())).apply();
    }

    private static JSONObject postForm(String endpoint, String[][] fields) throws Exception {
        StringBuilder body = new StringBuilder();
        for (String[] field : fields) {
            if (body.length() > 0) {
                body.append('&');
            }
            body.append(encode(field[0])).append('=').append(encode(field[1]));
        }
        byte[] payload = body.toString().getBytes(StandardCharsets.UTF_8);
        HttpURLConnection connection = (HttpURLConnection) new URL(endpoint).openConnection();
        try {
            connection.setConnectTimeout(20_000);
            connection.setReadTimeout(20_000);
            connection.setRequestMethod("POST");
            connection.setDoOutput(true);
            connection.setRequestProperty("Content-Type",
                    "application/x-www-form-urlencoded; charset=UTF-8");
            connection.getOutputStream().write(payload);
            int status = connection.getResponseCode();
            InputStream input = status / 100 == 2
                    ? connection.getInputStream() : connection.getErrorStream();
            String responseBody = readAll(input);
            try {
                return new JSONObject(responseBody);
            } catch (Exception error) {
                throw new IOException("Token endpoint HTTP " + status);
            }
        } finally {
            connection.disconnect();
        }
    }

    private static String readAll(InputStream input) throws IOException {
        if (input == null) {
            return "";
        }
        try (InputStream stream = input;
             java.io.ByteArrayOutputStream output = new java.io.ByteArrayOutputStream()) {
            byte[] buffer = new byte[8192];
            int read;
            while ((read = stream.read(buffer)) != -1) {
                output.write(buffer, 0, read);
                if (output.size() > 1024 * 1024) {
                    break;
                }
            }
            return output.toString("UTF-8");
        }
    }

    private static byte[] randomBytes(SecureRandom random, int count) {
        byte[] bytes = new byte[count];
        random.nextBytes(bytes);
        return bytes;
    }

    private static String base64Url(byte[] bytes) {
        return Base64.encodeToString(bytes, Base64.URL_SAFE | Base64.NO_WRAP
                | Base64.NO_PADDING);
    }

    static String encode(String value) {
        try {
            return URLEncoder.encode(value == null ? "" : value, "UTF-8");
        } catch (Exception error) {
            return value == null ? "" : value;
        }
    }
}
