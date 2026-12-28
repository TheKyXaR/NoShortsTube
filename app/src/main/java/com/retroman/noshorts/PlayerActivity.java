package com.retroman.noshorts;

import android.app.Activity;
import android.os.Bundle;
import android.webkit.WebChromeClient;
import android.webkit.WebSettings;
import android.webkit.WebView;
import android.webkit.WebViewClient;
import android.widget.Toast;

import java.net.URLEncoder;
import java.nio.charset.StandardCharsets;

public class PlayerActivity extends Activity {
    private WebView webView;

    @Override
    protected void onCreate(Bundle savedInstanceState) {
        super.onCreate(savedInstanceState);

        String videoId = getIntent().getStringExtra("videoId");
        if (videoId == null || !videoId.matches("[A-Za-z0-9_-]{11}")) {
            Toast.makeText(this, "Некоректний ID відео", Toast.LENGTH_LONG).show();
            finish();
            return;
        }

        webView = new WebView(this);
        setContentView(webView);

        WebSettings settings = webView.getSettings();
        settings.setJavaScriptEnabled(true);
        settings.setDomStorageEnabled(true);
        settings.setMediaPlaybackRequiresUserGesture(true);
        settings.setLoadWithOverviewMode(true);
        settings.setUseWideViewPort(true);

        webView.setWebChromeClient(new WebChromeClient());
        webView.setWebViewClient(new WebViewClient());

        // YouTube requires an HTTP Referer (or equivalent app identity) for embedded playback.
        // For Android WebView, Google's documented approach is to use the app ID as the
        // HTTPS host in loadDataWithBaseURL().
        String appOrigin = "https://com.retroman.noshorts";
        String encodedOrigin = URLEncoder.encode(appOrigin, StandardCharsets.UTF_8);
        String playerUrl = "https://www.youtube.com/embed/" + videoId
                + "?playsinline=1&enablejsapi=1&origin=" + encodedOrigin;

        String html = "<!doctype html>"
                + "<html><head>"
                + "<meta name=\"viewport\" content=\"width=device-width, initial-scale=1, maximum-scale=1\">"
                + "<meta name=\"referrer\" content=\"strict-origin-when-cross-origin\">"
                + "<style>html,body{margin:0;padding:0;background:#000;width:100%;height:100%;}"
                + ".player{width:100%;aspect-ratio:16/9;}iframe{width:100%;height:100%;border:0;}</style>"
                + "</head><body><div class=\"player\">"
                + "<iframe src=\"" + playerUrl + "\" title=\"YouTube video player\" "
                + "referrerpolicy=\"strict-origin-when-cross-origin\" "
                + "allow=\"accelerometer; autoplay; clipboard-write; encrypted-media; gyroscope; picture-in-picture; web-share\" "
                + "allowfullscreen></iframe>"
                + "</div></body></html>";

        webView.loadDataWithBaseURL(
                appOrigin + "/",
                html,
                "text/html",
                StandardCharsets.UTF_8.name(),
                null
        );
    }

    @Override
    protected void onDestroy() {
        if (webView != null) {
            webView.stopLoading();
            webView.loadUrl("about:blank");
            webView.destroy();
            webView = null;
        }
        super.onDestroy();
    }
}
