package app.docscan;

import android.Manifest;
import android.app.Activity;
import android.content.ContentValues;
import android.content.Intent;
import android.content.pm.PackageManager;
import android.graphics.Color;
import android.net.Uri;
import android.os.Bundle;
import android.provider.MediaStore;
import android.util.Base64;
import android.view.View;
import android.view.Window;
import android.webkit.*;
import android.widget.Toast;
import java.io.InputStream;
import java.io.OutputStream;
import java.io.ByteArrayOutputStream;

public class MainActivity extends Activity {
  private WebView web;
  private PermissionRequest pendingPerm;
  private ValueCallback<Uri[]> fileCb;
  private static final int REQ_CAM = 1, REQ_FILE = 2;

  @Override protected void onCreate(Bundle b) {
    super.onCreate(b);
    Window w = getWindow();
    w.setStatusBarColor(Color.parseColor("#f7f7f8"));
    w.getDecorView().setSystemUiVisibility(View.SYSTEM_UI_FLAG_LIGHT_STATUS_BAR);
    web = new WebView(this);
    setContentView(web);
    WebSettings s = web.getSettings();
    s.setJavaScriptEnabled(true);
    s.setDomStorageEnabled(true);
    s.setMediaPlaybackRequiresUserGesture(false);
    web.addJavascriptInterface(new Bridge(), "DocScanAndroid");
    web.setWebViewClient(new WebViewClient() {
      @Override public WebResourceResponse shouldInterceptRequest(WebView view, WebResourceRequest req) {
        Uri uri = req.getUrl();
        if (uri != null && "docscan.app".equals(uri.getHost())) {
          String path = uri.getPath();
          if (path != null && path.startsWith("/")) path = path.substring(1);
          if (path != null && !path.isEmpty() && !path.contains("..")) {
            try {
              InputStream is = getAssets().open(path);
              String mime = path.endsWith(".js") ? "application/javascript"
                : path.endsWith(".css") ? "text/css"
                : path.endsWith(".html") ? "text/html"
                : path.endsWith(".svg") ? "image/svg+xml"
                : "application/octet-stream";
              WebResourceResponse resp = new WebResourceResponse(mime, "UTF-8", is);
              if (path.startsWith("vendor/")) {
                java.util.Map<String, String> headers = new java.util.HashMap<>();
                headers.put("Cache-Control", "public, max-age=31536000, immutable");
                resp.setResponseHeaders(headers);
              }
              return resp;
            } catch (Exception ignored) {}
          }
        }
        return super.shouldInterceptRequest(view, req);
      }
    });
    web.setWebChromeClient(new WebChromeClient() {
      @Override public void onPermissionRequest(final PermissionRequest r) {
        runOnUiThread(() -> {
          if (checkSelfPermission(Manifest.permission.CAMERA) == PackageManager.PERMISSION_GRANTED) r.grant(r.getResources());
          else { pendingPerm = r; requestPermissions(new String[]{Manifest.permission.CAMERA}, REQ_CAM); }
        });
      }
      @Override public boolean onShowFileChooser(WebView v, ValueCallback<Uri[]> cb, FileChooserParams p) {
        if (fileCb != null) fileCb.onReceiveValue(null);
        fileCb = cb;
        Intent i = new Intent(Intent.ACTION_GET_CONTENT);
        i.addCategory(Intent.CATEGORY_OPENABLE);
        String[] accepts = p != null ? p.getAcceptTypes() : null;
        boolean pdfOnly = accepts != null && accepts.length > 0 && accepts[0] != null
          && (accepts[0].contains("pdf")) && !accepts[0].contains("image");
        if (pdfOnly) {
          i.setType("application/pdf");
        } else {
          i.setType("*/*");
          i.putExtra(Intent.EXTRA_MIME_TYPES, new String[]{"image/*", "application/pdf"});
          i.putExtra(Intent.EXTRA_ALLOW_MULTIPLE, true);
        }
        try { startActivityForResult(Intent.createChooser(i, pdfOnly ? "Select PDF" : "Select images or PDF"), REQ_FILE); }
        catch (Exception e) { fileCb = null; return false; }
        return true;
      }
    });
    try (InputStream in = getAssets().open("index.html"); ByteArrayOutputStream o = new ByteArrayOutputStream()) {
      byte[] buf = new byte[16384]; int n;
      while ((n = in.read(buf)) > 0) o.write(buf, 0, n);
      // https base URL => secure context, required for getUserMedia
      web.loadDataWithBaseURL("https://docscan.app/", o.toString("UTF-8"), "text/html", "UTF-8", null);
    } catch (Exception e) { Toast.makeText(this, "Failed to load app", Toast.LENGTH_LONG).show(); }
  }

  @Override public void onRequestPermissionsResult(int code, String[] p, int[] res) {
    if (code == REQ_CAM && pendingPerm != null) {
      if (res.length > 0 && res[0] == PackageManager.PERMISSION_GRANTED) pendingPerm.grant(pendingPerm.getResources());
      else pendingPerm.deny();
      pendingPerm = null;
    }
  }

  @Override protected void onActivityResult(int req, int res, Intent data) {
    if (req == REQ_FILE && fileCb != null) {
      Uri[] out = null;
      if (res == RESULT_OK && data != null) {
        if (data.getClipData() != null) {
          int n = data.getClipData().getItemCount(); out = new Uri[n];
          for (int i = 0; i < n; i++) out[i] = data.getClipData().getItemAt(i).getUri();
        } else if (data.getData() != null) out = new Uri[]{data.getData()};
      }
      fileCb.onReceiveValue(out); fileCb = null;
    }
  }

  @Override public void onBackPressed() {
    web.evaluateJavascript("(function(){var d=document.querySelector('dialog[open]');if(d){d.close();return 1}return 0})()", v -> {
      if (!"1".equals(v)) finish();
    });
  }

  class Bridge {
    @JavascriptInterface public void savePdf(String b64, String name) {
      try {
        byte[] bytes = Base64.decode(b64, Base64.DEFAULT);
        if (!name.toLowerCase().endsWith(".pdf")) name += ".pdf";
        ContentValues cv = new ContentValues();
        cv.put(MediaStore.Downloads.DISPLAY_NAME, name);
        cv.put(MediaStore.Downloads.MIME_TYPE, "application/pdf");
        cv.put(MediaStore.Downloads.RELATIVE_PATH, "Download/DocScan");
        final Uri uri = getContentResolver().insert(MediaStore.Downloads.EXTERNAL_CONTENT_URI, cv);
        try (OutputStream os = getContentResolver().openOutputStream(uri)) { os.write(bytes); }
        runOnUiThread(() -> {
          Toast.makeText(MainActivity.this, "Saved to Downloads/DocScan", Toast.LENGTH_LONG).show();
          Intent v = new Intent(Intent.ACTION_VIEW).setDataAndType(uri, "application/pdf").addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION);
          try { startActivity(Intent.createChooser(v, "Open PDF")); } catch (Exception ignored) {}
        });
      } catch (Exception e) {
        runOnUiThread(() -> Toast.makeText(MainActivity.this, "Save failed: " + e.getMessage(), Toast.LENGTH_LONG).show());
      }
    }
  }
}
