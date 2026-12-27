package com.meu.jarvis;

import android.Manifest;
import android.app.Activity;
import android.content.Intent;
import android.content.pm.PackageManager;
import android.os.Bundle;
import android.view.WindowManager;
import android.webkit.JavascriptInterface;
import android.webkit.PermissionRequest;
import android.webkit.WebChromeClient;
import android.webkit.WebResourceRequest;
import android.webkit.WebResourceResponse;
import android.webkit.WebView;
import android.webkit.WebViewClient;

/** Câmera do Jarvis: olhar um objeto ou ler gestos. */
public class OlhosActivity extends Activity {
    private static OlhosActivity aberta;
    private WebView web;
    private String endereco;

    static void fechar() {
        OlhosActivity a = aberta;
        if (a != null) a.runOnUiThread(a::finish);
    }

    @Override
    protected void onCreate(Bundle state) {
        super.onCreate(state);
        aberta = this;
        getWindow().addFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON);
        web = new WebView(this);
        web.getSettings().setJavaScriptEnabled(true);
        web.getSettings().setMediaPlaybackRequiresUserGesture(false);
        web.addJavascriptInterface(new Ponte(), "Android");
        web.setWebViewClient(new WebViewClient() {
            @Override
            public WebResourceResponse shouldInterceptRequest(WebView v, WebResourceRequest r) {
                if (!"jarvis.local".equals(r.getUrl().getHost())) return null;
                try {
                    return new WebResourceResponse("text/html", "UTF-8",
                            getAssets().open("olhos.html"));
                } catch (java.io.IOException e) {
                    return null;
                }
            }

            @Override
            public boolean shouldOverrideUrlLoading(WebView v, WebResourceRequest r) {
                return true;
            }
        });
        web.setWebChromeClient(new WebChromeClient() {
            @Override
            public void onPermissionRequest(PermissionRequest pedido) {
                if ("jarvis.local".equals(pedido.getOrigin().getHost())) {
                    pedido.grant(new String[]{PermissionRequest.RESOURCE_VIDEO_CAPTURE});
                } else {
                    pedido.deny();
                }
            }
        });
        setContentView(web);
        abrir(getIntent());
    }

    private void abrir(Intent i) {
        endereco = "https://jarvis.local/olhos.html?"
                + (i.getBooleanExtra("gestos", false) ? "gestos" : "ver");
        if (checkSelfPermission(Manifest.permission.CAMERA)
                == PackageManager.PERMISSION_GRANTED) {
            web.loadUrl(endereco);
        } else {
            requestPermissions(new String[]{Manifest.permission.CAMERA}, 3);
        }
    }

    public class Ponte {
        @JavascriptInterface
        public void foto(String base64) {
            JarvisService s = JarvisService.instancia;
            if (s != null) s.analisar(base64);
            runOnUiThread(OlhosActivity.this::finish);
        }

        @JavascriptInterface
        public void gesto(String nome) {
            JarvisService s = JarvisService.instancia;
            if (s != null) s.gesto(nome);
        }
    }

    @Override
    protected void onNewIntent(Intent i) {
        super.onNewIntent(i);
        abrir(i);
    }

    @Override
    public void onRequestPermissionsResult(int code, String[] perms, int[] results) {
        if (results.length > 0 && results[0] == PackageManager.PERMISSION_GRANTED) {
            web.loadUrl(endereco);
        } else {
            finish();
        }
    }

    @Override
    protected void onDestroy() {
        if (aberta == this) aberta = null;
        web.destroy();
        super.onDestroy();
    }
}
