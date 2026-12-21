package org.adham.drivdeck;

import android.annotation.SuppressLint;
import android.content.Intent;
import android.graphics.Bitmap;
import android.graphics.Color;
import android.graphics.Typeface;
import android.net.Uri;
import android.os.Bundle;
import android.os.Handler;
import android.os.Looper;
import android.view.Gravity;
import android.view.KeyEvent;
import android.view.View;
import android.view.ViewGroup;
import android.view.inputmethod.InputMethodManager;
import android.webkit.CookieManager;
import android.webkit.JavascriptInterface;
import android.webkit.WebResourceError;
import android.webkit.WebResourceRequest;
import android.webkit.WebResourceResponse;
import android.webkit.WebSettings;
import android.webkit.WebView;
import android.webkit.WebViewClient;
import android.widget.Button;
import android.widget.CheckedTextView;
import android.widget.EditText;
import android.widget.FrameLayout;
import android.widget.LinearLayout;
import android.widget.ScrollView;
import android.widget.SeekBar;
import android.widget.TextView;
import android.widget.Toast;

import java.io.ByteArrayInputStream;
import java.util.ArrayList;
import java.util.Collections;
import java.util.List;
import java.util.Locale;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.regex.Pattern;

public final class YouTubeActivity extends LocaleActivity {
    private static final Pattern VIDEO_ID = Pattern.compile("[A-Za-z0-9_-]{11}");
    private static final Pattern LIST_ID = Pattern.compile("[A-Za-z0-9_-]{10,100}");
    private static final String HOME_URL = "https://m.youtube.com/";
    private static final String JS_NAME = "AZAutoYouTube";
    private static final String JS_POLICY = """
            (() => {
              if (window.__azautoYouTubeInstalled) return;
              window.__azautoYouTubeInstalled = true;
              const stop = v => {
                try {
                  v.pause();
                  v.removeAttribute('src');
                  v.querySelectorAll('source').forEach(s => s.remove());
                } catch (_) {}
              };
              try {
                HTMLMediaElement.prototype.play = function() {
                  stop(this);
                  return Promise.reject(new DOMException('Use the car player', 'NotAllowedError'));
                };
              } catch (_) {}
              const protect = () => {
                if (document.head && !document.getElementById('azauto-media-policy')) {
                  const meta = document.createElement('meta');
                  meta.id = 'azauto-media-policy';
                  meta.httpEquiv = 'Content-Security-Policy';
                  meta.content = "media-src 'none'; object-src 'none'; worker-src 'none'";
                  document.head.prepend(meta);
                }
                document.querySelectorAll('video,audio').forEach(stop);
              };
              new MutationObserver(protect).observe(document, {childList:true, subtree:true});
              document.addEventListener('play', e => stop(e.target), true);
              const videoId = url => {
                try {
                  const u = new URL(url, location.href);
                  if (u.protocol !== 'https:') return '';
                  const host = u.hostname.toLowerCase();
                  let id = '';
                  if (host === 'youtu.be') {
                    id = u.pathname.split('/').filter(Boolean)[0] || '';
                  } else if (host === 'youtube.com' || host === 'www.youtube.com'
                      || host === 'm.youtube.com' || host === 'music.youtube.com') {
                    if (u.pathname === '/watch') {
                      id = u.searchParams.get('v') || '';
                    } else {
                      const parts = u.pathname.split('/').filter(Boolean);
                      if ((parts[0] === 'shorts' || parts[0] === 'live'
                          || parts[0] === 'embed' || parts[0] === 'v') && parts[1]) {
                        id = parts[1];
                      }
                    }
                  }
                  return /^[A-Za-z0-9_-]{11}$/.test(id) ? id : '';
                } catch (_) {
                  return '';
                }
              };
              const send = (url, title) => {
                if (!videoId(url)) return false;
                if (window.AZAutoYouTube && typeof window.AZAutoYouTube.select === 'function') {
                  window.AZAutoYouTube.select(String(url), String(title || document.title || ''));
                }
                return true;
              };
              document.addEventListener('click', e => {
                const a = e.target.closest?.('a[href]');
                if (!a || !videoId(a.href)) return;
                e.preventDefault();
                e.stopImmediatePropagation();
                send(a.href, a.getAttribute('aria-label') || a.getAttribute('title') || '');
              }, true);
              for (const method of ['pushState','replaceState']) {
                const original = history[method];
                history[method] = function(state, title, url) {
                  if (url) {
                    const next = new URL(url, location.href);
                    if (videoId(next.href)) {
                      send(next.href, title || document.title || '');
                      return;
                    }
                  }
                  return original.apply(this, arguments);
                };
              }
              let lastLocation = location.href;
              setInterval(() => {
                if (location.href !== lastLocation) {
                  lastLocation = location.href;
                  if (videoId(location.href)) send(location.href, document.title);
                }
              }, 300);
              protect();
            })();
            """;

    private final Handler handler = new Handler(Looper.getMainLooper());
    private WebView webView;
    private FrameLayout webFrame;
    private EditText videoInput;
    private EditText searchInput;
    private TextView status;
    private TextView connectionStatus;
    private LinearLayout linkCard;
    private Button pasteLinkButton;
    private Button backButton;
    private TextView playbackTitle;
    private TextView playbackProgress;
    private SeekBar playbackSeek;
    private Button playbackPlayPause;
    private Button playbackStop;
    private Button playbackCar;
    private Button playbackExpand;
    private LinearLayout playbackBody;
    private boolean playbackExpanded;
    private boolean playbackSeeking;
    private boolean destroyed;

    private LinearLayout accountCard;
    private LinearLayout accountList;
    private TextView accountStatus;
    private TextView accountNote;
    private TextView subscriptionsHeader;
    private EditText clientIdInput;
    private Button accountLogin;
    private Button accountLogout;
    private Button channelBack;
    private Button loadMoreSubscriptions;
    private YouTubeAuth youtubeAuth;
    private final ExecutorService accountExecutor = Executors.newSingleThreadExecutor();
    private final List<YouTubeData.Subscription> subscriptions = new ArrayList<>();
    private String subscriptionsPageToken = "";
    private boolean subscriptionsLoaded;
    private boolean loadingSubscriptions;
    private boolean channelOpen;

    private final Runnable refresh = new Runnable() {
        @Override
        public void run() {
            if (destroyed) {
                return;
            }
            updateConnectionStatus();
            renderPlayback();
            handler.postDelayed(this, 500);
        }
    };

    @Override
    protected void onCreate(Bundle savedInstanceState) {
        super.onCreate(savedInstanceState);
        youtubeAuth = new YouTubeAuth(this);
        LinearLayout root = new LinearLayout(this);
        root.setOrientation(LinearLayout.VERTICAL);
        root.setBackground(UiKit.appBackground(this));
        int padding = UiKit.dp(this, 12);
        root.setPadding(padding, padding, padding, padding);

        LinearLayout headerRow = UiKit.row(this);
        LinearLayout headerText = new LinearLayout(this);
        headerText.setOrientation(LinearLayout.VERTICAL);
        headerText.addView(UiKit.eyebrow(this, "AZAUTO"));
        headerText.addView(UiKit.text(this, getString(R.string.youtube_title), 20,
                Theme.color(this, R.color.deck_text), true));
        headerRow.addView(headerText, new LinearLayout.LayoutParams(0,
                ViewGroup.LayoutParams.WRAP_CONTENT, 1f));
        connectionStatus = UiKit.text(this, "", 11, Theme.color(this, R.color.deck_accent), true);
        connectionStatus.setGravity(Gravity.CENTER);
        connectionStatus.setPadding(UiKit.dp(this, 10), UiKit.dp(this, 6),
                UiKit.dp(this, 10), UiKit.dp(this, 6));
        connectionStatus.setBackground(UiKit.shape(UiKit.withAlpha(0xFF00D2FF, 24),
                UiKit.dp(this, 18), UiKit.withAlpha(0xFF00D2FF, 80), UiKit.dp(this, 1)));
        headerRow.addView(connectionStatus);
        root.addView(headerRow, UiKit.fullWidth(this));
        TextView note = UiKit.muted(this, getString(R.string.youtube_note));
        note.setTextSize(11);
        note.setMaxLines(2);
        note.setEllipsize(android.text.TextUtils.TruncateAt.END);
        note.setPadding(0, UiKit.dp(this, 2), 0, UiKit.dp(this, 4));
        root.addView(note, UiKit.fullWidth(this));

        // Two rows so the labels fit without ellipsis in every language.
        LinearLayout toolbar = UiKit.row(this);
        backButton = toolbarButton(toolbar, getString(R.string.youtube_back),
                v -> navigateBack());
        toolbarButton(toolbar, getString(R.string.youtube_home),
                v -> webView.loadUrl(HOME_URL));
        toolbarButton(toolbar, getString(R.string.youtube_reload), v -> webView.reload());
        root.addView(toolbar, UiKit.fullWidth(this, 46));
        LinearLayout toolbarLinks = UiKit.row(this);
        pasteLinkButton = toolbarButton(toolbarLinks, getString(R.string.youtube_paste_link),
                v -> toggleLinkCard());
        toolbarButton(toolbarLinks, getString(R.string.youtube_account),
                v -> toggleAccountView());
        root.addView(toolbarLinks, UiKit.fullWidth(this, 46));

        LinearLayout searchRow = UiKit.row(this);
        searchInput = UiKit.input(this, getString(R.string.youtube_search_hint), false);
        searchInput.setSingleLine(true);
        searchInput.setImeOptions(android.view.inputmethod.EditorInfo.IME_ACTION_GO);
        searchInput.setOnEditorActionListener((view, actionId, event) -> {
            if (actionId == android.view.inputmethod.EditorInfo.IME_ACTION_GO
                    || (event != null && event.getKeyCode() == KeyEvent.KEYCODE_ENTER
                    && event.getAction() == KeyEvent.ACTION_DOWN)) {
                searchYouTube();
                return true;
            }
            return false;
        });
        LinearLayout.LayoutParams searchParams = new LinearLayout.LayoutParams(
                0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f);
        searchParams.setMargins(UiKit.dp(this, 4), UiKit.dp(this, 4),
                UiKit.dp(this, 4), UiKit.dp(this, 4));
        searchRow.addView(searchInput, searchParams);
        Button search = UiKit.button(this, getString(R.string.youtube_search),
                UiKit.ButtonStyle.PRIMARY);
        search.setOnClickListener(v -> searchYouTube());
        searchRow.addView(search, UiKit.weighted(this));
        root.addView(searchRow, UiKit.fullWidth(this, 46));

        webFrame = new FrameLayout(this);
        webFrame.setBackground(UiKit.shape(Color.BLACK, UiKit.dp(this, 18),
                Theme.color(this, R.color.deck_border), UiKit.dp(this, 1)));
        webFrame.setClipToOutline(true);
        root.addView(webFrame, new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, 0, 1f));
        setupWebView(webFrame);

        linkCard = UiKit.card(this);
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
        linkCard.setVisibility(View.GONE);
        root.addView(linkCard);

        accountCard = UiKit.card(this);
        accountCard.setVisibility(View.GONE);
        LinearLayout accountHeader = UiKit.row(this);
        accountHeader.setGravity(Gravity.CENTER_VERTICAL);
        TextView accountTitle = UiKit.section(this, getString(R.string.youtube_account_title));
        accountTitle.setTextSize(13);
        accountHeader.addView(accountTitle, new LinearLayout.LayoutParams(0,
                ViewGroup.LayoutParams.WRAP_CONTENT, 1f));
        Button closeAccount = UiKit.circleButton(this, "✕", 36, 15,
                Theme.color(this, R.color.deck_surface_elevated), Theme.color(this, R.color.deck_text));
        closeAccount.setContentDescription(getString(R.string.youtube_account_close));
        closeAccount.setOnClickListener(v -> closeAccountView());
        accountHeader.addView(closeAccount, new LinearLayout.LayoutParams(
                UiKit.dp(this, 36), UiKit.dp(this, 36)));
        accountCard.addView(accountHeader, UiKit.fullWidth(this));

        accountStatus = UiKit.text(this, "", 12, Theme.color(this, R.color.deck_accent), true);
        accountStatus.setPadding(0, UiKit.dp(this, 6), 0, UiKit.dp(this, 6));
        accountCard.addView(accountStatus, UiKit.fullWidth(this));

        LinearLayout clientRow = UiKit.row(this);
        clientIdInput = UiKit.input(this, getString(R.string.youtube_client_id_hint), false);
        clientIdInput.setSingleLine(true);
        clientIdInput.setTextSize(11);
        clientIdInput.setInputType(android.text.InputType.TYPE_CLASS_TEXT
                | android.text.InputType.TYPE_TEXT_VARIATION_URI);
        clientRow.addView(clientIdInput, new LinearLayout.LayoutParams(0,
                ViewGroup.LayoutParams.WRAP_CONTENT, 1f));
        Button clientIdSave = UiKit.button(this, getString(R.string.youtube_client_id_save),
                UiKit.ButtonStyle.SECONDARY);
        clientIdSave.setTextSize(12);
        clientIdSave.setOnClickListener(v -> saveClientId());
        clientRow.addView(clientIdSave, UiKit.weighted(this));
        accountCard.addView(clientRow, UiKit.fullWidth(this));

        accountNote = UiKit.muted(this, getString(R.string.youtube_account_note));
        accountNote.setTextSize(11);
        accountCard.addView(accountNote, UiKit.fullWidth(this));

        LinearLayout accountButtons = UiKit.row(this);
        accountLogin = UiKit.button(this, getString(R.string.youtube_login),
                UiKit.ButtonStyle.PRIMARY);
        accountLogin.setTextSize(12);
        accountLogin.setOnClickListener(v -> startLogin());
        accountLogout = UiKit.button(this, getString(R.string.youtube_logout),
                UiKit.ButtonStyle.SECONDARY);
        accountLogout.setTextSize(12);
        accountLogout.setOnClickListener(v -> logoutAccount());
        accountButtons.addView(accountLogin, UiKit.weighted(this));
        accountButtons.addView(accountLogout, UiKit.weighted(this));
        accountCard.addView(accountButtons, UiKit.fullWidth(this, 46));

        subscriptionsHeader = UiKit.section(this, getString(R.string.youtube_subscriptions));
        subscriptionsHeader.setTextSize(12);
        accountCard.addView(subscriptionsHeader, UiKit.fullWidth(this));

        channelBack = UiKit.button(this, getString(R.string.youtube_channel_back),
                UiKit.ButtonStyle.GHOST);
        channelBack.setTextSize(12);
        channelBack.setVisibility(View.GONE);
        channelBack.setOnClickListener(v -> showSubscriptions());
        accountCard.addView(channelBack, UiKit.fullWidth(this, 40));

        ScrollView accountScroll = new ScrollView(this);
        accountScroll.setFillViewport(false);
        accountList = new LinearLayout(this);
        accountList.setOrientation(LinearLayout.VERTICAL);
        accountList.setPadding(0, UiKit.dp(this, 4), 0, UiKit.dp(this, 4));
        accountScroll.addView(accountList);
        accountCard.addView(accountScroll, new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, 0, 1f));

        loadMoreSubscriptions = UiKit.button(this, getString(R.string.youtube_load_more),
                UiKit.ButtonStyle.SECONDARY);
        loadMoreSubscriptions.setTextSize(12);
        loadMoreSubscriptions.setVisibility(View.GONE);
        loadMoreSubscriptions.setOnClickListener(v -> loadSubscriptions(true));
        accountCard.addView(loadMoreSubscriptions, UiKit.fullWidth(this, 44));

        root.addView(accountCard, new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, 0, 1f));

        LinearLayout playbackCard = UiKit.card(this);
        LinearLayout playbackHeader = UiKit.row(this);
        LinearLayout playbackText = new LinearLayout(this);
        playbackText.setOrientation(LinearLayout.VERTICAL);
        TextView controlsLabel = UiKit.section(this,
                getString(R.string.youtube_phone_controls));
        controlsLabel.setTextSize(11);
        playbackText.addView(controlsLabel);
        playbackTitle = UiKit.text(this, getString(R.string.youtube_choose_video), 14,
                Theme.color(this, R.color.deck_text), true);
        playbackTitle.setMaxLines(1);
        playbackTitle.setEllipsize(android.text.TextUtils.TruncateAt.END);
        playbackText.addView(playbackTitle);
        status = UiKit.text(this, getString(R.string.youtube_controller_only), 11,
                Theme.color(this, R.color.deck_muted), true);
        status.setMaxLines(1);
        status.setEllipsize(android.text.TextUtils.TruncateAt.END);
        playbackText.addView(status);
        playbackHeader.addView(playbackText, new LinearLayout.LayoutParams(0,
                ViewGroup.LayoutParams.WRAP_CONTENT, 1f));

        playbackPlayPause = UiKit.circleButton(this, "▶", 44, 17,
                Theme.color(this, R.color.deck_accent), Theme.color(this, R.color.deck_accent_dark));
        playbackPlayPause.setContentDescription(getString(R.string.play));
        playbackPlayPause.setOnClickListener(v -> toggleYouTube());
        playbackStop = UiKit.circleButton(this, "■", 44, 15,
                Theme.color(this, R.color.deck_surface_elevated), Theme.color(this, R.color.deck_danger));
        playbackStop.setContentDescription(getString(R.string.stop));
        playbackStop.setOnClickListener(v -> stopYouTube());
        playbackExpand = UiKit.circleButton(this, "▾", 40, 16,
                Theme.color(this, R.color.deck_surface_elevated), Theme.color(this, R.color.deck_text));
        playbackExpand.setContentDescription(getString(R.string.playback_controls));
        playbackExpand.setOnClickListener(v -> setPlaybackExpanded(!playbackExpanded));
        LinearLayout.LayoutParams p1 = new LinearLayout.LayoutParams(UiKit.dp(this, 44),
                UiKit.dp(this, 44));
        p1.setMarginStart(UiKit.dp(this, 6));
        LinearLayout.LayoutParams p2 = new LinearLayout.LayoutParams(UiKit.dp(this, 44),
                UiKit.dp(this, 44));
        p2.setMarginStart(UiKit.dp(this, 6));
        LinearLayout.LayoutParams p3 = new LinearLayout.LayoutParams(UiKit.dp(this, 40),
                UiKit.dp(this, 40));
        p3.setMarginStart(UiKit.dp(this, 6));
        playbackHeader.addView(playbackPlayPause, p1);
        playbackHeader.addView(playbackStop, p2);
        playbackHeader.addView(playbackExpand, p3);
        playbackCard.addView(playbackHeader, UiKit.fullWidth(this));

        playbackBody = new LinearLayout(this);
        playbackBody.setOrientation(LinearLayout.VERTICAL);
        playbackCard.addView(playbackBody, UiKit.fullWidth(this));
        playbackProgress = UiKit.muted(this, "");
        playbackProgress.setTypeface(Typeface.MONOSPACE);
        playbackProgress.setTextSize(11);
        playbackProgress.setGravity(Gravity.END);
        playbackProgress.setPadding(0, UiKit.dp(this, 6), 0, 0);
        playbackBody.addView(playbackProgress, UiKit.fullWidth(this));
        playbackSeek = UiKit.seekBar(this);
        playbackSeek.setMinHeight(UiKit.dp(this, 32));
        playbackSeek.setPadding(0, 0, 0, 0);
        playbackSeek.setOnSeekBarChangeListener(new SeekBar.OnSeekBarChangeListener() {
            @Override
            public void onProgressChanged(SeekBar bar, int value, boolean fromUser) {
            }

            @Override
            public void onStartTrackingTouch(SeekBar bar) {
                playbackSeeking = true;
            }

            @Override
            public void onStopTrackingTouch(SeekBar bar) {
                playbackSeekToFraction(bar.getProgress() / 1000f);
                playbackSeeking = false;
                renderPlayback();
            }
        });
        playbackBody.addView(playbackSeek, UiKit.fullWidth(this));

        LinearLayout bodyRow = UiKit.row(this);
        final int seekStep = PlaybackPrefs.seekSeconds(this);
        Button back = UiKit.button(this, getString(R.string.playback_seek_back, seekStep),
                UiKit.ButtonStyle.SECONDARY);
        back.setTextSize(12);
        back.setOnClickListener(v -> seekYouTubeBy(-seekStep));
        Button forward = UiKit.button(this, getString(R.string.playback_seek_forward, seekStep),
                UiKit.ButtonStyle.SECONDARY);
        forward.setTextSize(12);
        forward.setOnClickListener(v -> seekYouTubeBy(seekStep));
        playbackCar = UiKit.button(this, getString(R.string.show_car_player),
                UiKit.ButtonStyle.SECONDARY);
        playbackCar.setTextSize(12);
        playbackCar.setOnClickListener(v -> showCarPlayer());
        bodyRow.addView(back, UiKit.weighted(this));
        bodyRow.addView(forward, UiKit.weighted(this));
        bodyRow.addView(playbackCar, UiKit.weighted(this));
        playbackBody.addView(bodyRow, UiKit.fullWidth(this, 46));
        playbackBody.setVisibility(View.GONE);
        root.addView(playbackCard);

        setContentView(root);
        UiKit.applySystemBarInsets(root);
        updateConnectionStatus();
        renderPlayback();
    }

    private Button toolbarButton(LinearLayout toolbar, String label,
                                 View.OnClickListener listener) {
        Button button = UiKit.button(this, label, UiKit.ButtonStyle.SECONDARY);
        button.setTextSize(12);
        button.setSingleLine(true);
        button.setEllipsize(android.text.TextUtils.TruncateAt.END);
        button.setOnClickListener(listener);
        toolbar.addView(button, UiKit.weighted(this));
        return button;
    }

    @SuppressLint("SetJavaScriptEnabled")
    private void setupWebView(FrameLayout container) {
        webView = new WebView(this);
        if ((getApplicationInfo().flags & android.content.pm.ApplicationInfo.FLAG_DEBUGGABLE) != 0) {
            WebView.setWebContentsDebuggingEnabled(true);
        }
        webView.setBackgroundColor(Color.BLACK);
        WebSettings settings = webView.getSettings();
        settings.setJavaScriptEnabled(true);
        settings.setDomStorageEnabled(true);
        settings.setMediaPlaybackRequiresUserGesture(true);
        settings.setAllowFileAccess(false);
        settings.setAllowContentAccess(false);
        settings.setMixedContentMode(WebSettings.MIXED_CONTENT_NEVER_ALLOW);
        settings.setSupportMultipleWindows(false);
        settings.setJavaScriptCanOpenWindowsAutomatically(false);
        CookieManager.getInstance().setAcceptCookie(true);
        CookieManager.getInstance().setAcceptThirdPartyCookies(webView, true);
        webView.setWebChromeClient(new android.webkit.WebChromeClient() {
            @Override
            public boolean onConsoleMessage(android.webkit.ConsoleMessage message) {
                android.util.Log.d("AZAutoYouTubeBrowser", message.message() + " @ "
                        + message.lineNumber());
                return true;
            }
        });
        webView.setWebViewClient(new WebViewClient() {
            @Override
            public boolean shouldOverrideUrlLoading(WebView view, WebResourceRequest request) {
                return request.isForMainFrame() && handleNavigation(request.getUrl());
            }

            @Override
            public boolean shouldOverrideUrlLoading(WebView view, String url) {
                return handleNavigation(Uri.parse(url));
            }

            @Override
            public void onPageStarted(WebView view, String url, Bitmap favicon) {
                injectPolicy();
                updateBackButton();
            }

            @Override
            public void onPageCommitVisible(WebView view, String url) {
                injectPolicy();
            }

            @Override
            public void onPageFinished(WebView view, String url) {
                injectPolicy();
                updateBackButton();
            }

            @Override
            public WebResourceResponse shouldInterceptRequest(WebView view,
                                                              WebResourceRequest request) {
                return isBlockedMedia(request.getUrl()) ? blockedResponse() : null;
            }

            @Override
            public void onReceivedError(WebView view, WebResourceRequest request,
                                        WebResourceError error) {
                if (request.isForMainFrame()) {
                    status.setText(R.string.youtube_no_internet);
                    status.setTextColor(Theme.color(YouTubeActivity.this, R.color.deck_danger));
                }
            }
        });
        webView.addJavascriptInterface(new YouTubeBridge(), JS_NAME);
        container.addView(webView, new FrameLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.MATCH_PARENT));
        webView.loadUrl(HOME_URL);
    }

    private boolean handleNavigation(Uri uri) {
        if (uri == null) {
            return true;
        }
        String scheme = uri.getScheme();
        if (scheme == null) {
            return false;
        }
        if (!"https".equalsIgnoreCase(scheme)) {
            return true;
        }
        if (isVideoUri(uri)) {
            selectVideo(uri.toString(), "");
            return true;
        }
        String host = host(uri);
        return !(isYouTubeHost(host) || isGoogleHost(host));
    }

    private void injectPolicy() {
        if (webView != null && isTrustedPage(webView.getUrl())) {
            webView.evaluateJavascript(JS_POLICY, null);
        }
    }

    private static WebResourceResponse blockedResponse() {
        return new WebResourceResponse("text/plain", "UTF-8", 204, "No Content",
                Collections.singletonMap("Cache-Control", "no-store"),
                new ByteArrayInputStream(new byte[0]));
    }

    private static boolean isBlockedMedia(Uri uri) {
        String host = host(uri);
        String path = uri.getPath();
        path = path == null ? "" : path.toLowerCase(Locale.US);
        return host.endsWith("googlevideo.com")
                || path.contains("/videoplayback")
                || path.contains("/youtubei/v1/player")
                || path.startsWith("/embed/")
                || path.endsWith("/sw.js")
                || path.matches(".*\\.(mp4|m4a|mp3|webm|m3u8|mpd|ogg|wav|aac)$");
    }

    private static boolean isVideoUri(Uri uri) {
        return "https".equalsIgnoreCase(uri.getScheme())
                && isYouTubeHost(host(uri)) && parseVideoId(uri.toString()) != null;
    }

    private static boolean isTrustedPage(String url) {
        if (url == null) {
            return false;
        }
        try {
            Uri uri = Uri.parse(url);
            return "https".equalsIgnoreCase(uri.getScheme())
                    && (isYouTubeHost(host(uri)) || isGoogleHost(host(uri)));
        } catch (RuntimeException ignored) {
            return false;
        }
    }

    private static boolean isYouTubeHost(String host) {
        return "youtube.com".equals(host) || host.endsWith(".youtube.com")
                || "youtu.be".equals(host);
    }

    private static boolean isGoogleHost(String host) {
        return "google.com".equals(host) || host.endsWith(".google.com")
                || host.startsWith("accounts.google.");
    }

    private static String host(Uri uri) {
        String value = uri.getHost();
        return value == null ? "" : value.toLowerCase(Locale.US);
    }

    private void selectVideo(String url, String title) {
        if (destroyed) {
            return;
        }
        String videoId = parseVideoId(url);
        if (videoId == null) {
            return;
        }
        playVideo(videoId, parseListId(url), title);
    }

    private void playVideo(String videoId, String listId, String title) {
        if (!CarConnectionState.isConnected(this)) {
            status.setText(R.string.car_not_connected_message);
            status.setTextColor(Theme.color(this, R.color.deck_danger));
            return;
        }
        String safeTitle = title == null ? "" : title.trim();
        if (safeTitle.isEmpty() || "youtube".equalsIgnoreCase(safeTitle)) {
            safeTitle = getString(R.string.youtube_title);
        }
        CarSessionState.playYouTube(videoId, safeTitle, listId);
        new YouTubeHistory(this).record(videoId, safeTitle);
        CarSessionState.lastCarMessage = getString(R.string.youtube_car_opened);
        status.setText(getString(R.string.youtube_selected, safeTitle));
        status.setTextColor(Theme.color(this, R.color.deck_accent));
        Toast.makeText(this, R.string.youtube_started, Toast.LENGTH_SHORT).show();
        renderPlayback();
    }

    private void playOnCar() {
        String value = videoInput.getText().toString().trim();
        String videoId = parseVideoId(value);
        if (videoId == null) {
            status.setText(R.string.youtube_invalid_link);
            status.setTextColor(Theme.color(this, R.color.deck_danger));
            return;
        }
        playVideo(videoId, parseListId(value), getString(R.string.youtube_title));
    }

    private void searchYouTube() {
        String query = searchInput.getText().toString().trim();
        if (query.isEmpty()) {
            return;
        }
        webView.loadUrl("https://m.youtube.com/results?search_query=" + Uri.encode(query));
        hideKeyboard(searchInput);
    }

    private void setPlaybackExpanded(boolean expanded) {
        playbackExpanded = expanded;
        playbackBody.setVisibility(expanded ? View.VISIBLE : View.GONE);
        playbackExpand.setText(expanded ? "▴" : "▾");
    }

    private void toggleLinkCard() {
        boolean show = linkCard.getVisibility() != View.VISIBLE;
        linkCard.setVisibility(show ? View.VISIBLE : View.GONE);
        pasteLinkButton.setText(show ? R.string.youtube_hide_link : R.string.youtube_paste_link);
        if (show) {
            videoInput.requestFocus();
        }
    }

    private void toggleAccountView() {
        if (accountCard.getVisibility() == View.VISIBLE) {
            closeAccountView();
        } else {
            openAccountView();
        }
    }

    private void openAccountView() {
        linkCard.setVisibility(View.GONE);
        pasteLinkButton.setText(R.string.youtube_paste_link);
        webFrame.setVisibility(View.GONE);
        accountCard.setVisibility(View.VISIBLE);
        clientIdInput.clearFocus();
        accountCard.setFocusableInTouchMode(true);
        accountCard.requestFocus();
        hideKeyboard(clientIdInput);
        refreshAccountState();
        if (youtubeAuth.isSignedIn() && !subscriptionsLoaded && !loadingSubscriptions) {
            loadSubscriptions(false);
        }
    }

    private void closeAccountView() {
        accountCard.setVisibility(View.GONE);
        webFrame.setVisibility(View.VISIBLE);
    }

    private void refreshAccountState() {
        boolean hasClient = youtubeAuth.clientId().endsWith(".apps.googleusercontent.com");
        boolean signedIn = youtubeAuth.isSignedIn();
        clientIdInput.setText(youtubeAuth.clientId());
        accountLogin.setVisibility(signedIn ? View.GONE : View.VISIBLE);
        accountLogout.setVisibility(signedIn ? View.VISIBLE : View.GONE);
        subscriptionsHeader.setVisibility(signedIn ? View.VISIBLE : View.GONE);
        loadMoreSubscriptions.setVisibility(
                signedIn && !channelOpen && !subscriptionsPageToken.isEmpty()
                        ? View.VISIBLE : View.GONE);
        if (!hasClient) {
            accountStatus.setText(R.string.youtube_account_setup);
            accountStatus.setTextColor(Theme.color(this, R.color.deck_muted));
        } else if (signedIn) {
            String channel = youtubeAuth.channelTitle();
            accountStatus.setText(channel.isEmpty()
                    ? getString(R.string.youtube_signed_in_as, "Google")
                    : getString(R.string.youtube_signed_in_as, channel));
            accountStatus.setTextColor(Theme.color(this, R.color.deck_accent));
        } else {
            accountStatus.setText(R.string.youtube_account_signed_out);
            accountStatus.setTextColor(Theme.color(this, R.color.deck_muted));
        }
    }

    private void saveClientId() {
        String value = clientIdInput.getText().toString().trim();
        if (!value.endsWith(".apps.googleusercontent.com")) {
            Toast.makeText(this, R.string.youtube_client_id_invalid, Toast.LENGTH_LONG).show();
            return;
        }
        youtubeAuth.setClientId(value);
        Toast.makeText(this, R.string.youtube_client_id_saved, Toast.LENGTH_SHORT).show();
        refreshAccountState();
    }

    private void startLogin() {
        if (!youtubeAuth.clientId().endsWith(".apps.googleusercontent.com")) {
            Toast.makeText(this, R.string.youtube_client_id_invalid, Toast.LENGTH_LONG).show();
            clientIdInput.requestFocus();
            return;
        }
        accountStatus.setText(R.string.youtube_login_started);
        accountStatus.setTextColor(Theme.color(this, R.color.deck_accent));
        youtubeAuth.signIn(this, (success, message) -> handler.post(() -> {
            if (destroyed) {
                return;
            }
            if (success) {
                subscriptions.clear();
                subscriptionsPageToken = "";
                subscriptionsLoaded = false;
                channelOpen = false;
                accountList.removeAllViews();
                refreshAccountState();
                loadSubscriptions(false);
            } else {
                accountStatus.setText(message);
                accountStatus.setTextColor(Theme.color(this, R.color.deck_danger));
            }
        }));
    }

    private void logoutAccount() {
        youtubeAuth.signOut();
        clearAccountLists();
        Toast.makeText(this, R.string.youtube_signed_out, Toast.LENGTH_SHORT).show();
        refreshAccountState();
    }

    private void clearAccountLists() {
        subscriptions.clear();
        subscriptionsPageToken = "";
        subscriptionsLoaded = false;
        channelOpen = false;
        accountList.removeAllViews();
        channelBack.setVisibility(View.GONE);
        loadMoreSubscriptions.setVisibility(View.GONE);
    }

    private void handleSessionExpired() {
        youtubeAuth.signOut();
        clearAccountLists();
        refreshAccountState();
        accountStatus.setText(R.string.youtube_session_expired);
        accountStatus.setTextColor(Theme.color(this, R.color.deck_danger));
    }

    private void loadSubscriptions(boolean more) {
        if (loadingSubscriptions) {
            return;
        }
        loadingSubscriptions = true;
        channelOpen = false;
        channelBack.setVisibility(View.GONE);
        loadMoreSubscriptions.setVisibility(View.GONE);
        accountStatus.setText(R.string.youtube_subscriptions_loading);
        accountStatus.setTextColor(Theme.color(this, R.color.deck_accent));
        accountExecutor.execute(() -> {
            try {
                String token = youtubeAuth.accessToken();
                YouTubeData.Page<YouTubeData.Subscription> page =
                        YouTubeData.subscriptions(token, more ? subscriptionsPageToken : "");
                handler.post(() -> {
                    if (destroyed) {
                        return;
                    }
                    loadingSubscriptions = false;
                    if (!more) {
                        subscriptions.clear();
                    }
                    subscriptions.addAll(page.items);
                    subscriptionsPageToken = page.nextPageToken;
                    subscriptionsLoaded = true;
                    renderSubscriptions();
                });
            } catch (YouTubeData.AuthExpiredException expired) {
                handler.post(() -> {
                    loadingSubscriptions = false;
                    if (!destroyed) {
                        handleSessionExpired();
                    }
                });
            } catch (YouTubeData.QuotaException quota) {
                handler.post(() -> {
                    loadingSubscriptions = false;
                    if (!destroyed) {
                        accountStatus.setText(R.string.youtube_quota_exceeded);
                        accountStatus.setTextColor(Theme.color(this, R.color.deck_danger));
                    }
                });
            } catch (Exception error) {
                handler.post(() -> {
                    loadingSubscriptions = false;
                    if (!destroyed) {
                        accountStatus.setText(getString(R.string.youtube_login_failed,
                                String.valueOf(error.getMessage())));
                        accountStatus.setTextColor(Theme.color(this, R.color.deck_danger));
                    }
                });
            }
        });
    }

    private void renderSubscriptions() {
        channelOpen = false;
        channelBack.setVisibility(View.GONE);
        accountList.removeAllViews();
        subscriptionsHeader.setVisibility(View.VISIBLE);
        subscriptionsHeader.setText(subscriptions.isEmpty()
                ? getString(R.string.youtube_subscriptions)
                : getString(R.string.youtube_subscriptions_loaded, subscriptions.size()));
        if (subscriptions.isEmpty()) {
            accountStatus.setText(R.string.youtube_subscriptions_empty);
            accountStatus.setTextColor(Theme.color(this, R.color.deck_muted));
        } else {
            accountStatus.setText("");
        }
        for (YouTubeData.Subscription subscription : subscriptions) {
            CheckedTextView row = UiKit.listItem(this, subscription.title,
                    getString(R.string.youtube_channel_label));
            row.setOnClickListener(v -> openChannel(subscription));
            LinearLayout.LayoutParams params = UiKit.fullWidth(this);
            params.bottomMargin = UiKit.dp(this, 8);
            accountList.addView(row, params);
        }
        loadMoreSubscriptions.setVisibility(
                subscriptionsPageToken.isEmpty() ? View.GONE : View.VISIBLE);
    }

    private void showSubscriptions() {
        channelOpen = false;
        renderSubscriptions();
    }

    private void openChannel(YouTubeData.Subscription subscription) {
        channelOpen = true;
        channelBack.setVisibility(View.VISIBLE);
        subscriptionsHeader.setText(subscription.title);
        loadMoreSubscriptions.setVisibility(View.GONE);
        accountList.removeAllViews();
        accountStatus.setText(getString(R.string.youtube_channel_loading, subscription.title));
        accountStatus.setTextColor(Theme.color(this, R.color.deck_accent));
        accountExecutor.execute(() -> {
            try {
                String token = youtubeAuth.accessToken();
                YouTubeData.Page<YouTubeData.Video> page =
                        YouTubeData.uploads(token, subscription.channelId);
                handler.post(() -> {
                    if (destroyed || !channelOpen) {
                        return;
                    }
                    accountList.removeAllViews();
                    if (page.items.isEmpty()) {
                        accountStatus.setText(R.string.youtube_channel_empty);
                        accountStatus.setTextColor(Theme.color(this, R.color.deck_muted));
                        return;
                    }
                    accountStatus.setText("");
                    for (YouTubeData.Video video : page.items) {
                        CheckedTextView row = UiKit.listItem(this, video.title,
                                video.channel.isEmpty()
                                        ? getString(R.string.youtube_video_label)
                                        : video.channel);
                        row.setOnClickListener(v -> playVideo(video.videoId, "", video.title));
                        LinearLayout.LayoutParams params = UiKit.fullWidth(this);
                        params.bottomMargin = UiKit.dp(this, 8);
                        accountList.addView(row, params);
                    }
                });
            } catch (YouTubeData.AuthExpiredException expired) {
                handler.post(() -> {
                    if (!destroyed) {
                        handleSessionExpired();
                    }
                });
            } catch (YouTubeData.QuotaException quota) {
                handler.post(() -> {
                    if (!destroyed) {
                        accountStatus.setText(R.string.youtube_quota_exceeded);
                        accountStatus.setTextColor(Theme.color(this, R.color.deck_danger));
                    }
                });
            } catch (Exception error) {
                handler.post(() -> {
                    if (!destroyed) {
                        accountStatus.setText(getString(R.string.youtube_login_failed,
                                String.valueOf(error.getMessage())));
                        accountStatus.setTextColor(Theme.color(this, R.color.deck_danger));
                    }
                });
            }
        });
    }

    private void navigateBack() {
        if (accountCard.getVisibility() == View.VISIBLE) {
            closeAccountView();
        } else if (linkCard.getVisibility() == View.VISIBLE) {
            toggleLinkCard();
        } else if (webView.canGoBack()) {
            webView.goBack();
        } else {
            webView.loadUrl(HOME_URL);
        }
        updateBackButton();
    }

    private void updateBackButton() {
        backButton.setEnabled(webView != null && webView.canGoBack());
        backButton.setAlpha(backButton.isEnabled() ? 1f : 0.45f);
    }

    private void updateConnectionStatus() {
        boolean connected = CarConnectionState.isConnected(this);
        connectionStatus.setText(connected ? R.string.phone_pill_connected
                : R.string.car_not_connected);
        int tint = getColor(connected ? R.color.deck_accent : R.color.deck_danger);
        connectionStatus.setTextColor(tint);
        connectionStatus.setBackground(UiKit.shape(UiKit.withAlpha(tint, 24),
                UiKit.dp(this, 18), UiKit.withAlpha(tint, 80), UiKit.dp(this, 1)));
    }

    private void renderPlayback() {
        if (playbackTitle == null) {
            return;
        }
        boolean active = CarSessionState.youtubeActive;
        if (!active) {
            playbackTitle.setText(R.string.youtube_choose_video);
            status.setText(R.string.youtube_controller_only);
            status.setTextColor(Theme.color(this, R.color.deck_muted));
            playbackProgress.setVisibility(View.GONE);
            updatePlaybackSeek(0, 0);
            playbackPlayPause.setText("▶");
            playbackPlayPause.setEnabled(false);
            playbackStop.setEnabled(false);
            playbackCar.setEnabled(CarConnectionState.isConnected(this));
            return;
        }
        playbackTitle.setText(CarSessionState.youtubeTitle);
        status.setTextColor(Theme.color(this, R.color.deck_accent));
        if (CarSessionState.YOUTUBE_NO_INTERNET.equals(CarSessionState.youtubeError)) {
            status.setText(R.string.youtube_no_internet);
            status.setTextColor(Theme.color(this, R.color.deck_danger));
        } else if (!CarSessionState.youtubeError.isEmpty()) {
            status.setText(getString(R.string.youtube_error,
                    CarSessionState.youtubeError));
            status.setTextColor(Theme.color(this, R.color.deck_danger));
        } else if (CarSessionState.youtubeState == 3) {
            status.setText(R.string.youtube_buffering);
        } else if (CarSessionState.youtubeState == 0) {
            status.setText(R.string.player_ended);
        } else if (CarSessionState.youtubeState == 1) {
            status.setText(R.string.player_playing);
        } else if (CarSessionState.youtubeState == 2 || CarSessionState.youtubeState == 5) {
            status.setText(R.string.player_paused);
        } else {
            status.setText(R.string.youtube_loading);
        }
        if (CarSessionState.youtubeDurationMs > 0) {
            playbackProgress.setText(getString(R.string.playback_progress,
                    formatTime(CarSessionState.youtubePositionMs),
                    formatTime(CarSessionState.youtubeDurationMs)));
            playbackProgress.setVisibility(View.VISIBLE);
            updatePlaybackSeek(CarSessionState.youtubePositionMs,
                    CarSessionState.youtubeDurationMs);
        } else {
            playbackProgress.setVisibility(View.GONE);
            updatePlaybackSeek(0, 0);
        }
        playbackPlayPause.setText(CarSessionState.YOUTUBE_NO_INTERNET.equals(
                CarSessionState.youtubeError)
                ? "↻"
                : CarSessionState.youtubeState == 1 ? "❚❚" : "▶");
        playbackPlayPause.setEnabled(CarConnectionState.isConnected(this));
        playbackStop.setEnabled(true);
        playbackCar.setEnabled(CarConnectionState.isConnected(this));
    }

    private void toggleYouTube() {
        if (!CarSessionState.youtubeActive) {
            return;
        }
        if (!CarConnectionState.isConnected(this)) {
            Toast.makeText(this, R.string.car_not_connected_message, Toast.LENGTH_LONG).show();
            return;
        }
        if (CarSessionState.YOUTUBE_NO_INTERNET.equals(CarSessionState.youtubeError)) {
            CarSessionState.youtubeRequestGeneration++;
            return;
        }
        CarSessionState.commandYouTube(CarSessionState.youtubeState == 1
                ? "if (window.player) player.pauseVideo();"
                : "if (window.player) player.playVideo();");
    }

    private void seekYouTubeBy(int seconds) {
        if (!CarSessionState.youtubeActive) {
            return;
        }
        CarSessionState.commandYouTube("if (window.player) { var t = player.getCurrentTime() + "
                + seconds + "; player.seekTo(t, true); }");
    }

    private void playbackSeekToFraction(float fraction) {
        if (!CarSessionState.youtubeActive || CarSessionState.youtubeDurationMs <= 0) {
            return;
        }
        fraction = Math.max(0f, Math.min(1f, fraction));
        long targetMs = (long) (CarSessionState.youtubeDurationMs * fraction);
        CarSessionState.commandYouTube("if (window.player) player.seekTo("
                + (targetMs / 1000f) + ", true);");
        CarSessionState.youtubePositionMs = targetMs;
    }

    private void updatePlaybackSeek(long positionMs, long durationMs) {
        boolean available = durationMs > 0;
        playbackSeek.setEnabled(available);
        playbackSeek.setAlpha(available ? 1f : 0.4f);
        playbackSeek.setVisibility(available ? View.VISIBLE : View.GONE);
        if (playbackSeeking) {
            return;
        }
        if (!available) {
            playbackSeek.setProgress(0);
            return;
        }
        int value = (int) Math.max(0, Math.min(1000,
                Math.round(positionMs * 1000f / durationMs)));
        playbackSeek.setProgress(value);
    }

    private void stopYouTube() {
        CarSessionState.commandYouTube("if (window.player) player.stopVideo();");
        CarSessionState.youtubeActive = false;
        CarSessionState.youtubeRequestGeneration++;
        CarSessionState.showPlayer = false;
        status.setText(R.string.youtube_controller_only);
        status.setTextColor(Theme.color(this, R.color.deck_accent));
        renderPlayback();
    }

    private void showCarPlayer() {
        if (!CarConnectionState.isConnected(this)) {
            Toast.makeText(this, R.string.car_not_connected_message, Toast.LENGTH_LONG).show();
            return;
        }
        if (CarSessionState.carVisible) {
            CarSessionState.showPlayer = true;
            return;
        }
        Toast.makeText(this, R.string.car_launch_started, Toast.LENGTH_SHORT).show();
        new CarProjectionLauncher(this, DriveCarActivity.class).start((success, launchStatus) -> {
            if (isFinishing() || isDestroyed()) {
                return;
            }
            if (success) {
                CarSessionState.showPlayer = true;
                CarSessionState.lastCarMessage = getString(R.string.car_launch_success);
                Toast.makeText(this, R.string.car_launch_success, Toast.LENGTH_SHORT).show();
            } else {
                Toast.makeText(this, R.string.car_launch_failed, Toast.LENGTH_LONG).show();
            }
        });
    }

    private void hideKeyboard(EditText input) {
        InputMethodManager manager = getSystemService(InputMethodManager.class);
        if (manager != null) {
            manager.hideSoftInputFromWindow(input.getWindowToken(), 0);
        }
    }

    private String formatTime(long milliseconds) {
        long seconds = Math.max(0, milliseconds / 1000);
        long minutes = seconds / 60;
        long hours = minutes / 60;
        minutes %= 60;
        seconds %= 60;
        return hours > 0
                ? String.format(Locale.US, "%d:%02d:%02d", hours, minutes, seconds)
                : String.format(Locale.US, "%d:%02d", minutes, seconds);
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

    private static String parseListId(String value) {
        if (value == null) {
            return "";
        }
        try {
            String listId = Uri.parse(value).getQueryParameter("list");
            return listId != null && LIST_ID.matcher(listId).matches() ? listId : "";
        } catch (RuntimeException ignored) {
            return "";
        }
    }

    private static String validId(String value) {
        return value != null && VIDEO_ID.matcher(value).matches() ? value : null;
    }

    private final class YouTubeBridge {
        @JavascriptInterface
        public void select(String url, String title) {
            handler.post(() -> {
                if (destroyed || webView == null || !isTrustedPage(webView.getUrl())) {
                    return;
                }
                selectVideo(url, title);
            });
        }
    }

    @Override
    protected void onResume() {
        super.onResume();
        if (webView != null) {
            webView.onResume();
        }
        handler.removeCallbacks(refresh);
        handler.post(refresh);
    }

    @Override
    protected void onPause() {
        handler.removeCallbacks(refresh);
        if (webView != null) {
            webView.onPause();
        }
        super.onPause();
    }

    @Override
    public void onBackPressed() {
        if (accountCard != null && accountCard.getVisibility() == View.VISIBLE) {
            closeAccountView();
        } else if (linkCard.getVisibility() == View.VISIBLE) {
            toggleLinkCard();
        } else if (webView != null && webView.canGoBack()) {
            webView.goBack();
        } else {
            super.onBackPressed();
        }
    }

    @Override
    protected void onDestroy() {
        destroyed = true;
        handler.removeCallbacksAndMessages(null);
        youtubeAuth.cancel();
        accountExecutor.shutdownNow();
        if (webView != null) {
            webView.loadUrl("about:blank");
            webView.removeJavascriptInterface(JS_NAME);
            webView.destroy();
            webView = null;
        }
        CookieManager.getInstance().flush();
        super.onDestroy();
    }
}
