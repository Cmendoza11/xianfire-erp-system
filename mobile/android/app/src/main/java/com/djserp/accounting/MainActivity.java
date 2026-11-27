package com.djserp.accounting;

import android.annotation.SuppressLint;
import android.app.Activity;
import android.app.DownloadManager;
import android.content.ActivityNotFoundException;
import android.content.ContentValues;
import android.content.Context;
import android.content.Intent;
import android.graphics.Bitmap;
import android.net.Uri;
import android.os.Build;
import android.os.Bundle;
import android.os.Environment;
import android.print.PrintAttributes;
import android.print.PrintManager;
import android.provider.MediaStore;
import android.util.Base64;
import android.view.Gravity;
import android.view.View;
import android.webkit.CookieManager;
import android.webkit.JavascriptInterface;
import android.webkit.URLUtil;
import android.webkit.ValueCallback;
import android.webkit.WebChromeClient;
import android.webkit.WebResourceError;
import android.webkit.WebResourceRequest;
import android.webkit.WebSettings;
import android.webkit.WebView;
import android.webkit.WebViewClient;
import android.widget.FrameLayout;
import android.widget.ProgressBar;
import android.widget.Toast;
import android.window.OnBackInvokedDispatcher;

import java.io.File;
import java.io.FileOutputStream;
import java.io.OutputStream;

/** Shows the Accounting web app full screen, with uploads, downloads, printing and the back button. */
public class MainActivity extends Activity {
    private static final int PICK_FILE = 1;
    private static final String RETRY = "app://retry";
    private static final String CHANGE_SERVER = "app://server";

    // Runs on every page: printing goes to Android's print service and blob CSV exports are saved as files.
    private static final String BRIDGE_JS = "(function(){if(window.__djApp)return;window.__djApp=1;"
            + "window.print=function(){DJApp.print(document.title);};"
            + "var click=HTMLAnchorElement.prototype.click;"
            + "HTMLAnchorElement.prototype.click=function(){var a=this;"
            + "if(a.href&&a.href.indexOf('blob:')===0&&a.download){fetch(a.href).then(function(r){return r.blob();})"
            + ".then(function(b){var f=new FileReader();f.onload=function(){DJApp.save(a.download,b.type||'text/csv',"
            + "String(f.result).split(',')[1]);};f.readAsDataURL(b);});return;}return click.call(a);};})();";

    private WebView web;
    private ProgressBar progress;
    private ValueCallback<Uri[]> pendingUpload;

    @SuppressLint("SetJavaScriptEnabled")
    @Override
    protected void onCreate(Bundle savedInstanceState) {
        super.onCreate(savedInstanceState);
        if (Server.get(this).isEmpty()) {
            startActivity(new Intent(this, SetupActivity.class));
            finish();
            return;
        }

        FrameLayout root = new FrameLayout(this);
        root.setBackgroundColor(Ui.CANVAS);
        web = new WebView(this);
        web.setBackgroundColor(Ui.CANVAS);
        root.addView(web, new FrameLayout.LayoutParams(FrameLayout.LayoutParams.MATCH_PARENT,
                FrameLayout.LayoutParams.MATCH_PARENT));
        progress = new ProgressBar(this, null, android.R.attr.progressBarStyleHorizontal);
        progress.setProgressTintList(android.content.res.ColorStateList.valueOf(Ui.GOLD));
        root.addView(progress, new FrameLayout.LayoutParams(FrameLayout.LayoutParams.MATCH_PARENT,
                Ui.dp(this, 3), Gravity.TOP));
        Ui.padForSystemBars(root);
        setContentView(root);

        WebSettings settings = web.getSettings();
        settings.setJavaScriptEnabled(true);
        settings.setDomStorageEnabled(true);
        settings.setTextZoom(100);
        settings.setAllowFileAccess(false);
        settings.setUserAgentString(settings.getUserAgentString() + " DJsERPAccountingApp/1.0");
        CookieManager.getInstance().setAcceptCookie(true);
        web.addJavascriptInterface(new Bridge(), "DJApp");

        web.setWebViewClient(new WebViewClient() {
            @Override
            public boolean shouldOverrideUrlLoading(WebView view, WebResourceRequest request) {
                Uri uri = request.getUrl();
                String url = uri.toString();
                if (RETRY.equals(url)) {
                    view.loadUrl(Server.get(MainActivity.this) + "/admin");
                    return true;
                }
                if (CHANGE_SERVER.equals(url)) {
                    startActivity(new Intent(MainActivity.this, SetupActivity.class));
                    return true;
                }
                if (Server.owns(MainActivity.this, uri)) return false;
                openOutside(uri);
                return true;
            }

            @Override
            public void onPageStarted(WebView view, String url, Bitmap favicon) {
                progress.setVisibility(View.VISIBLE);
            }

            @Override
            public void onPageFinished(WebView view, String url) {
                progress.setVisibility(View.GONE);
                view.evaluateJavascript(BRIDGE_JS, null);
                CookieManager.getInstance().flush();
            }

            @Override
            public void onReceivedError(WebView view, WebResourceRequest request, WebResourceError error) {
                if (request.isForMainFrame()) showOffline(String.valueOf(error.getDescription()));
            }
        });

        web.setWebChromeClient(new WebChromeClient() {
            @Override
            public void onProgressChanged(WebView view, int newProgress) {
                progress.setProgress(newProgress);
            }

            @Override
            public boolean onShowFileChooser(WebView view, ValueCallback<Uri[]> callback, FileChooserParams params) {
                if (pendingUpload != null) pendingUpload.onReceiveValue(null);
                pendingUpload = callback;
                try {
                    startActivityForResult(params.createIntent(), PICK_FILE);
                } catch (ActivityNotFoundException e) {
                    pendingUpload = null;
                    toast("No app can pick a file");
                    return false;
                }
                return true;
            }
        });

        web.setDownloadListener((url, userAgent, contentDisposition, mimeType, contentLength) -> {
            if (!url.startsWith("http")) return;
            String name = URLUtil.guessFileName(url, contentDisposition, mimeType);
            DownloadManager.Request download = new DownloadManager.Request(Uri.parse(url))
                    .setMimeType(mimeType)
                    .addRequestHeader("Cookie", CookieManager.getInstance().getCookie(url))
                    .addRequestHeader("User-Agent", userAgent)
                    .setTitle(name)
                    .setNotificationVisibility(DownloadManager.Request.VISIBILITY_VISIBLE_NOTIFY_COMPLETED);
            // The public Downloads folder needs no permission from Android 10; older phones use the app's folder.
            if (Build.VERSION.SDK_INT >= 29) {
                download.setDestinationInExternalPublicDir(Environment.DIRECTORY_DOWNLOADS, name);
            } else {
                download.setDestinationInExternalFilesDir(this, Environment.DIRECTORY_DOWNLOADS, name);
            }
            ((DownloadManager) getSystemService(Context.DOWNLOAD_SERVICE)).enqueue(download);
            toast("Downloading " + name);
        });

        if (Build.VERSION.SDK_INT >= 33) {
            getOnBackInvokedDispatcher().registerOnBackInvokedCallback(
                    OnBackInvokedDispatcher.PRIORITY_DEFAULT, this::goBack);
        }

        if (savedInstanceState == null || web.restoreState(savedInstanceState) == null) {
            web.loadUrl(Server.get(this) + "/admin");
        }
    }

    @Override
    protected void onSaveInstanceState(Bundle outState) {
        super.onSaveInstanceState(outState);
        if (web != null) web.saveState(outState);
    }

    @Override
    protected void onPause() {
        super.onPause();
        CookieManager.getInstance().flush();
    }

    @SuppressWarnings("deprecation")
    @Override
    public void onBackPressed() {
        goBack();
    }

    private void goBack() {
        if (web != null && web.canGoBack()) web.goBack();
        else finish();
    }

    @Override
    protected void onActivityResult(int requestCode, int resultCode, Intent data) {
        super.onActivityResult(requestCode, resultCode, data);
        if (requestCode != PICK_FILE || pendingUpload == null) return;
        pendingUpload.onReceiveValue(WebChromeClient.FileChooserParams.parseResult(resultCode, data));
        pendingUpload = null;
    }

    private void showOffline(String reason) {
        String html = "<html><head><meta name='viewport' content='width=device-width,initial-scale=1'><style>"
                + "body{background:#09090b;color:#f4f4f5;font-family:sans-serif;padding:32px 24px;margin:0}"
                + "h2{margin:24px 0 8px}p{color:#a1a1aa;line-height:1.5}a{display:block;text-align:center;"
                + "padding:14px;border-radius:10px;margin-top:14px;text-decoration:none;font-weight:bold}"
                + ".gold{background:#facc15;color:#111}.line{border:1px solid #3f3f46;color:#f4f4f5}</style></head><body>"
                + "<h2>Cannot reach the server</h2><p>Check your internet connection, then try again.<br><small>"
                + android.text.TextUtils.htmlEncode(reason) + "</small></p>"
                + "<a class='gold' href='" + RETRY + "'>Try again</a>"
                + "<a class='line' href='" + CHANGE_SERVER + "'>Change server address</a></body></html>";
        web.loadDataWithBaseURL(null, html, "text/html", "utf-8", null);
    }

    private void openOutside(Uri uri) {
        try {
            startActivity(new Intent(Intent.ACTION_VIEW, uri));
        } catch (ActivityNotFoundException e) {
            toast("No app can open this link");
        }
    }

    private void toast(String text) {
        Toast.makeText(this, text, Toast.LENGTH_SHORT).show();
    }

    /** Called from page JavaScript (see BRIDGE_JS). */
    private class Bridge {
        @JavascriptInterface
        public void print(String title) {
            runOnUiThread(() -> {
                PrintManager printer = (PrintManager) getSystemService(Context.PRINT_SERVICE);
                String job = title == null || title.isEmpty() ? "DJ's ERP report" : title;
                printer.print(job, web.createPrintDocumentAdapter(job), new PrintAttributes.Builder().build());
            });
        }

        @JavascriptInterface
        public void save(String name, String mimeType, String base64) {
            String file = name.replaceAll("[\\\\/:*?\"<>|]", "_");
            byte[] bytes = Base64.decode(base64, Base64.DEFAULT);
            try {
                if (Build.VERSION.SDK_INT >= 29) {
                    ContentValues values = new ContentValues();
                    values.put(MediaStore.Downloads.DISPLAY_NAME, file);
                    values.put(MediaStore.Downloads.MIME_TYPE, mimeType);
                    Uri target = getContentResolver().insert(MediaStore.Downloads.EXTERNAL_CONTENT_URI, values);
                    if (target == null) throw new IllegalStateException("no Downloads folder");
                    try (OutputStream out = getContentResolver().openOutputStream(target)) {
                        out.write(bytes);
                    }
                } else {
                    File dir = getExternalFilesDir(Environment.DIRECTORY_DOWNLOADS);
                    try (OutputStream out = new FileOutputStream(new File(dir, file))) {
                        out.write(bytes);
                    }
                }
                runOnUiThread(() -> toast("Saved " + file + " to Downloads"));
            } catch (Exception e) {
                runOnUiThread(() -> toast("Could not save " + file + ": " + e.getMessage()));
            }
        }
    }
}
