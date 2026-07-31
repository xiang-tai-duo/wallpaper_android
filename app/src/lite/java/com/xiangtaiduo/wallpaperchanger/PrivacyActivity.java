/*
 * PrivacyActivity.java
 *
 * Privacy Policy screen shown from the lite edition's About section.
 * Loads the policy from the public web (https://xiang-tai-duo.github.io/wallpaper_android/)
 * so there is a single source of truth shared with the GitHub Pages site.
 *
 * Author: Xiang Tai Duo <dev@xiangtaiduo.com>
 * Created: 2026-07-30
 */

package com.xiangtaiduo.wallpaperchanger;

import android.annotation.SuppressLint;
import android.content.Context;
import android.graphics.Bitmap;
import android.os.Bundle;
import android.view.View;
import android.webkit.WebView;
import android.webkit.WebViewClient;
import android.widget.ProgressBar;

import androidx.appcompat.app.AppCompatActivity;

public final class PrivacyActivity extends AppCompatActivity {

    @Override
    protected void attachBaseContext(Context base) {
        super.attachBaseContext(LocaleHelper.wrap(base));
    }

    @SuppressLint("SetJavaScriptEnabled")
    @Override
    protected void onCreate(Bundle savedInstanceState) {
        super.onCreate(savedInstanceState);
        setContentView(R.layout.activity_privacy);
        findViewById(R.id.buttonBack).setOnClickListener(v -> finish());

        WebView web = findViewById(R.id.webPrivacy);
        // Stay inside the configured policy URL; do not let the embedded
        // WebView follow arbitrary outbound links.
        web.setWebViewClient(new WebViewClient() {
            @Override
            public boolean shouldOverrideUrlLoading(WebView view, String url) {
                return !url.startsWith(getString(R.string.opensource_url));
            }

            @Override
            public void onPageStarted(WebView view, String url, Bitmap favicon) {
                findViewById(R.id.progress).setVisibility(View.VISIBLE);
            }

            @Override
            public void onPageFinished(WebView view, String url) {
                findViewById(R.id.progress).setVisibility(View.GONE);
            }
        });
        web.getSettings().setJavaScriptEnabled(false);
        web.loadUrl(getString(R.string.opensource_url));
    }

    @Override
    public void onBackPressed() {
        WebView web = findViewById(R.id.webPrivacy);
        if (web != null && web.canGoBack()) {
            web.goBack();
        } else {
            super.onBackPressed();
        }
    }
}
