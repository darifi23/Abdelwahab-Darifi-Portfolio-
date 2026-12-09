package com.darifi.portfolio;

import android.app.Activity;
import android.app.DownloadManager;
import android.content.ContentResolver;
import android.content.ContentValues;
import android.content.Context;
import android.content.Intent;
import android.net.Uri;
import android.os.Build;
import android.os.Bundle;
import android.os.Environment;
import android.provider.MediaStore;
import android.util.Base64;
import android.webkit.DownloadListener;
import android.webkit.WebResourceRequest;
import android.webkit.WebSettings;
import android.view.View;
import android.view.WindowInsets;
import android.widget.FrameLayout;
import android.webkit.WebView;
import android.webkit.WebViewClient;
import android.widget.Toast;

import java.io.ByteArrayOutputStream;
import java.io.File;
import java.io.FileOutputStream;
import java.io.InputStream;
import java.io.OutputStream;

public class MainActivity extends Activity {

    private static final String HOME_URL = "file:///android_asset/index.html";
    private static final String CV_NAME = "Abdelwahab-Darifi-CV.pdf";

    private WebView webView;

    @Override
    protected void onCreate(Bundle savedInstanceState) {
        super.onCreate(savedInstanceState);
        setContentView(R.layout.activity_main);
        webView = findViewById(R.id.webview);

        // Top-bar fix: the WebView draws edge-to-edge under the Android
        // status bar, so the clock sat on top of the pink AD logo and the
        // battery icons sat on the menu button. Give the status bar a
        // solid dark background and push the whole page below it.
        //
        // Why v1.3.1 and v1.3.2 changed nothing on Waha's phone: both
        // set the offset with WebView.setPadding(), and a WebView ignores
        // padding for its page content — the page never moved. The offset
        // now goes on the FrameLayout that holds the WebView instead: a
        // FrameLayout lays its children out inside its padding, so the
        // WebView (and with it the logo and menu) really does sit below
        // the status bar. The offset is the phone's own status-bar
        // height, with the WindowInsets value only ever raising it.
        // The CSS safe-area padding in index.html covers the same case in
        // browsers; the two do not stack, because once the WebView itself
        // is inset the page no longer reports a top safe-area inset.
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.LOLLIPOP) {
            getWindow().setStatusBarColor(0xFF0A0A0F);
            getWindow().getDecorView().setSystemUiVisibility(
                    View.SYSTEM_UI_FLAG_LAYOUT_STABLE);
        }
        final FrameLayout container = findViewById(R.id.container);
        container.setPadding(0, statusBarHeightPx(), 0, 0);
        container.setOnApplyWindowInsetsListener(new View.OnApplyWindowInsetsListener() {
            @Override
            public WindowInsets onApplyWindowInsets(View v, WindowInsets insets) {
                v.setPadding(0, Math.max(insets.getSystemWindowInsetTop(), statusBarHeightPx()), 0, 0);
                return insets;
            }
        });

        WebSettings s = webView.getSettings();
        s.setJavaScriptEnabled(true);
        s.setDomStorageEnabled(true);
        s.setAllowFileAccess(true);
        s.setAllowContentAccess(true);
        s.setLoadWithOverviewMode(true);
        s.setUseWideViewPort(true);
        s.setBuiltInZoomControls(false);
        s.setDisplayZoomControls(false);
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.LOLLIPOP) {
            s.setMixedContentMode(WebSettings.MIXED_CONTENT_COMPATIBILITY_MODE);
        }

        webView.setWebViewClient(new WebViewClient() {
            @Override
            public boolean shouldOverrideUrlLoading(WebView view, WebResourceRequest request) {
                return handleUrl(request.getUrl().toString());
            }

            @SuppressWarnings("deprecation")
            @Override
            public boolean shouldOverrideUrlLoading(WebView view, String url) {
                return handleUrl(url);
            }
        });

        webView.setDownloadListener(new DownloadListener() {
            @Override
            public void onDownloadStart(String url, String userAgent,
                                        String contentDisposition, String mimetype,
                                        long contentLength) {
                handleDownload(url, contentDisposition, mimetype);
            }
        });

        if (savedInstanceState != null) {
            webView.restoreState(savedInstanceState);
        } else {
            webView.loadUrl(HOME_URL);
        }
    }

    /** Exact height of the Android status bar on this phone, in pixels. */
    private int statusBarHeightPx() {
        int id = getResources().getIdentifier("status_bar_height", "dimen", "android");
        return id > 0 ? getResources().getDimensionPixelSize(id) : 0;
    }

    /** Returns true when the URL was handled outside the WebView. */
    private boolean handleUrl(String url) {
        if (url == null) return false;
        if (url.startsWith("file:///android_asset/")) {
            if (url.toLowerCase().endsWith(".pdf")) {
                saveAssetToDownloads(url.substring("file:///android_asset/".length()), CV_NAME);
                return true;
            }
            return false; // local page / anchor: stay in the WebView
        }
        if (url.startsWith("mailto:") || url.startsWith("tel:")) {
            openExternally(Intent.ACTION_VIEW, Uri.parse(url));
            return true;
        }
        if (url.startsWith("http://") || url.startsWith("https://")) {
            // External sites (stylefdar.com, balobali.ma, GitHub, …) open
            // in the system browser, never trapped inside the WebView.
            openExternally(Intent.ACTION_VIEW, Uri.parse(url));
            return true;
        }
        return false;
    }

    private void openExternally(String action, Uri uri) {
        try {
            Intent i = new Intent(action, uri);
            startActivity(i);
        } catch (Exception e) {
            Toast.makeText(this, "No app can open this link", Toast.LENGTH_SHORT).show();
        }
    }

    private void handleDownload(String url, String contentDisposition, String mimetype) {
        if (url == null) return;
        if (url.startsWith("blob:")) {
            // The contact form's message file is generated in-page as a blob;
            // WebView cannot hand a blob URL to native code.
            Toast.makeText(this,
                    "That file can't be saved from the app — open the portfolio in a browser to download it.",
                    Toast.LENGTH_LONG).show();
            return;
        }
        if (url.startsWith("data:")) {
            String name = filenameFromDisposition(contentDisposition);
            if (name == null) {
                // The CV button uses a data: PDF link; the name is not in the
                // disposition, so fall back to the known CV filename.
                name = CV_NAME;
            }
            int comma = url.indexOf(',');
            if (comma < 0) return;
            String meta = url.substring(5, comma);
            String dataPart = url.substring(comma + 1);
            try {
                byte[] bytes;
                if (meta.contains(";base64")) {
                    bytes = Base64.decode(dataPart, Base64.DEFAULT);
                } else {
                    bytes = Uri.decode(dataPart).getBytes("UTF-8");
                }
                saveBytesToDownloads(bytes, name, "application/pdf");
            } catch (Exception e) {
                Toast.makeText(this, "Couldn't save " + name, Toast.LENGTH_SHORT).show();
            }
            return;
        }
        if (url.startsWith("file:///android_asset/")) {
            saveAssetToDownloads(url.substring("file:///android_asset/".length()), CV_NAME);
            return;
        }
        if (url.startsWith("http://") || url.startsWith("https://")) {
            try {
                DownloadManager.Request req = new DownloadManager.Request(Uri.parse(url));
                String name = filenameFromDisposition(contentDisposition);
                if (name == null) name = Uri.parse(url).getLastPathSegment();
                if (name == null) name = "download";
                req.setDestinationInExternalPublicDir(Environment.DIRECTORY_DOWNLOADS, name);
                req.setNotificationVisibility(DownloadManager.Request.VISIBILITY_VISIBLE_NOTIFY_COMPLETED);
                ((DownloadManager) getSystemService(Context.DOWNLOAD_SERVICE)).enqueue(req);
                Toast.makeText(this, "Downloading " + name, Toast.LENGTH_SHORT).show();
            } catch (Exception e) {
                Toast.makeText(this, "Couldn't start download", Toast.LENGTH_SHORT).show();
            }
        }
    }

    private static String filenameFromDisposition(String disposition) {
        if (disposition == null) return null;
        int i = disposition.indexOf("filename=");
        if (i < 0) return null;
        String f = disposition.substring(i + 9).trim();
        if (f.startsWith("\"") && f.endsWith("\"") && f.length() > 1) {
            f = f.substring(1, f.length() - 1);
        }
        return f.isEmpty() ? null : f;
    }

    private void saveAssetToDownloads(String assetPath, String name) {
        try {
            InputStream in = getAssets().open(assetPath);
            byte[] bytes = readAll(in);
            in.close();
            saveBytesToDownloads(bytes, name, "application/pdf");
        } catch (Exception e) {
            Toast.makeText(this, "Couldn't save " + name, Toast.LENGTH_SHORT).show();
        }
    }

    private static byte[] readAll(InputStream in) throws Exception {
        ByteArrayOutputStream out = new ByteArrayOutputStream();
        byte[] buf = new byte[8192];
        int n;
        while ((n = in.read(buf)) != -1) out.write(buf, 0, n);
        return out.toByteArray();
    }

    private void saveBytesToDownloads(byte[] bytes, String name, String mime) {
        try {
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
                ContentValues values = new ContentValues();
                values.put(MediaStore.Downloads.DISPLAY_NAME, name);
                values.put(MediaStore.Downloads.MIME_TYPE, mime);
                values.put(MediaStore.Downloads.RELATIVE_PATH, Environment.DIRECTORY_DOWNLOADS);
                ContentResolver resolver = getContentResolver();
                Uri uri = resolver.insert(MediaStore.Downloads.EXTERNAL_CONTENT_URI, values);
                if (uri == null) throw new Exception("MediaStore insert failed");
                OutputStream out = resolver.openOutputStream(uri);
                out.write(bytes);
                out.close();
            } else {
                File dir = Environment.getExternalStoragePublicDirectory(Environment.DIRECTORY_DOWNLOADS);
                if (!dir.exists()) dir.mkdirs();
                FileOutputStream out = new FileOutputStream(new File(dir, name));
                out.write(bytes);
                out.close();
            }
            Toast.makeText(this, "Saved to Downloads: " + name, Toast.LENGTH_LONG).show();
        } catch (Exception e) {
            Toast.makeText(this, "Couldn't save " + name, Toast.LENGTH_SHORT).show();
        }
    }

    @Override
    protected void onSaveInstanceState(Bundle outState) {
        super.onSaveInstanceState(outState);
        if (webView != null) webView.saveState(outState);
    }

    @Override
    public void onBackPressed() {
        if (webView != null && webView.canGoBack()) {
            webView.goBack();
        } else {
            super.onBackPressed();
        }
    }
}
