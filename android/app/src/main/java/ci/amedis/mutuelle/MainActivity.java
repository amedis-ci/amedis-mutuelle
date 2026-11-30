package ci.amedis.mutuelle;

import android.annotation.SuppressLint;
import android.app.Activity;
import android.app.AlertDialog;
import android.content.ClipData;
import android.content.ClipboardManager;
import android.content.Context;
import android.content.Intent;
import android.content.pm.PackageInfo;
import android.graphics.Color;
import android.net.Uri;
import android.os.Bundle;
import android.provider.MediaStore;
import android.view.Window;
import android.webkit.JavascriptInterface;
import android.webkit.ValueCallback;
import android.webkit.WebChromeClient;
import android.webkit.WebResourceRequest;
import android.webkit.WebResourceResponse;
import android.webkit.WebSettings;
import android.webkit.WebView;
import android.webkit.WebViewClient;

import androidx.core.content.FileProvider;

import java.io.File;
import java.io.InputStream;
import java.util.HashMap;
import java.util.Map;

/**
 * AMEDIS Mutuelle : application des adhérents (Espace adhérent).
 * Les écrans (HTML/JS) sont servis depuis l'appli à l'adresse sécurisée
 * https://appassets.androidplatform.net/www/ et dialoguent avec le service
 * Google Apps Script de la mutuelle. Conçu par M. KAMAGATE, CIO Bouaké 2.
 */
public class MainActivity extends Activity {

    private static final String HOTE = "appassets.androidplatform.net";
    private static final String ACCUEIL = "https://" + HOTE + "/www/index.html";
    private static final int WEBVIEW_MINI = 80;
    private static final int CHOIX_FICHIER = 41;

    private WebView web;
    private ValueCallback<Uri[]> rappelFichier;
    private Uri photoCamera;

    @SuppressLint({"SetJavaScriptEnabled", "AddJavascriptInterface"})
    @Override
    protected void onCreate(Bundle etat) {
        super.onCreate(etat);
        Window f = getWindow();
        f.setStatusBarColor(Color.parseColor("#0d2b2a"));
        f.setNavigationBarColor(Color.parseColor("#ffffff"));

        web = new WebView(this);
        web.setBackgroundColor(Color.parseColor("#eef3f2"));
        WebSettings s = web.getSettings();
        s.setJavaScriptEnabled(true);
        s.setDomStorageEnabled(true);
        s.setAllowFileAccess(false);
        s.setAllowContentAccess(true);
        s.setSupportZoom(false);
        s.setTextZoom(100);
        s.setMixedContentMode(WebSettings.MIXED_CONTENT_NEVER_ALLOW);
        WebView.setWebContentsDebuggingEnabled(BuildConfig.DEBUG);

        web.addJavascriptInterface(new Pont(), "AmedisNatif");
        web.setWebViewClient(new WebViewClient() {
            @Override
            public WebResourceResponse shouldInterceptRequest(WebView v, WebResourceRequest r) {
                Uri u = r.getUrl();
                if (!HOTE.equals(u.getHost()) || u.getPath() == null || !u.getPath().startsWith("/www/")) return null;
                String chemin = u.getPath().substring(1);
                if (chemin.contains("..")) return null;
                try {
                    InputStream in = getAssets().open(chemin);
                    String type = chemin.endsWith(".html") ? "text/html" : chemin.endsWith(".png") ? "image/png" : chemin.endsWith(".js") ? "application/javascript" : "application/octet-stream";
                    WebResourceResponse rep = new WebResourceResponse(type, "utf-8", in);
                    Map<String, String> h = new HashMap<>();
                    h.put("Cache-Control", "no-cache");
                    rep.setResponseHeaders(h);
                    return rep;
                } catch (Exception e) {
                    return new WebResourceResponse("text/plain", "utf-8", 404, "Absent", new HashMap<String, String>(), null);
                }
            }

            @Override
            public boolean shouldOverrideUrlLoading(WebView v, WebResourceRequest r) {
                Uri u = r.getUrl();
                if (HOTE.equals(u.getHost())) return false;
                // WhatsApp, téléphone, navigateur : toujours hors de l'application
                try { startActivity(new Intent(Intent.ACTION_VIEW, u)); } catch (Exception ignore) { /* aucune appli */ }
                return true;
            }
        });
        web.setWebChromeClient(new WebChromeClient() {
            @Override
            public boolean onShowFileChooser(WebView v, ValueCallback<Uri[]> rappel, FileChooserParams p) {
                if (rappelFichier != null) rappelFichier.onReceiveValue(null);
                rappelFichier = rappel;
                ouvrirChoixPhoto(p != null && p.isCaptureEnabled());
                return true;
            }
        });
        setContentView(web);

        web.loadUrl(adresseDepart(getIntent()));
        verifierWebView();
    }

    /** Lien d'invitation (https://amedis-ci.github.io/amedis-mutuelle/?m=…&mat=…) : on transmet ses paramètres aux écrans. */
    private String adresseDepart(Intent i) {
        if (i != null && Intent.ACTION_VIEW.equals(i.getAction()) && i.getData() != null) {
            String q = i.getData().getEncodedQuery();
            if (q != null && !q.isEmpty()) return ACCUEIL + "?" + q;
        }
        return ACCUEIL;
    }

    @Override
    protected void onNewIntent(Intent i) {
        super.onNewIntent(i);
        setIntent(i);
        if (i != null && Intent.ACTION_VIEW.equals(i.getAction())) web.loadUrl(adresseDepart(i));
    }

    // ------------------------------------------------------------------ photo d'un justificatif : appareil photo ou galerie
    private void ouvrirChoixPhoto(boolean cameraDabord) {
        Intent galerie = new Intent(Intent.ACTION_GET_CONTENT);
        galerie.addCategory(Intent.CATEGORY_OPENABLE);
        galerie.setType("image/*");
        Intent[] extras = new Intent[0];
        photoCamera = null;
        try {
            File dossier = new File(getCacheDir(), "photos");
            if (!dossier.exists()) dossier.mkdirs();
            File fichier = new File(dossier, "photo_" + System.currentTimeMillis() + ".jpg");
            photoCamera = FileProvider.getUriForFile(this, getPackageName() + ".fichiers", fichier);
            Intent camera = new Intent(MediaStore.ACTION_IMAGE_CAPTURE);
            camera.putExtra(MediaStore.EXTRA_OUTPUT, photoCamera);
            camera.addFlags(Intent.FLAG_GRANT_WRITE_URI_PERMISSION | Intent.FLAG_GRANT_READ_URI_PERMISSION);
            if (camera.resolveActivity(getPackageManager()) != null) extras = new Intent[]{camera};
            else photoCamera = null;
        } catch (Exception e) { photoCamera = null; }
        Intent choix = Intent.createChooser(galerie, "Choisir une photo");
        if (extras.length > 0) choix.putExtra(Intent.EXTRA_INITIAL_INTENTS, extras);
        try {
            startActivityForResult(choix, CHOIX_FICHIER);
        } catch (Exception e) {
            if (rappelFichier != null) rappelFichier.onReceiveValue(null);
            rappelFichier = null;
        }
    }

    @Override
    protected void onActivityResult(int req, int code, Intent data) {
        super.onActivityResult(req, code, data);
        if (req != CHOIX_FICHIER || rappelFichier == null) return;
        Uri[] resultat = null;
        if (code == RESULT_OK) {
            if (data != null && data.getData() != null) resultat = new Uri[]{data.getData()};
            else if (photoCamera != null) resultat = new Uri[]{photoCamera};
        }
        rappelFichier.onReceiveValue(resultat);
        rappelFichier = null;
    }

    // ------------------------------------------------------------------ pont avec les écrans
    private class Pont {
        /** Lien d'invitation copié depuis WhatsApp. */
        @JavascriptInterface
        public String pressePapiers() {
            try {
                ClipboardManager cm = (ClipboardManager) getSystemService(Context.CLIPBOARD_SERVICE);
                if (cm == null || !cm.hasPrimaryClip()) return "";
                ClipData c = cm.getPrimaryClip();
                if (c == null || c.getItemCount() == 0) return "";
                CharSequence t = c.getItemAt(0).coerceToText(MainActivity.this);
                return t == null ? "" : t.toString();
            } catch (Exception e) { return ""; }
        }

        @JavascriptInterface
        public String version() { return BuildConfig.VERSION_NAME; }
    }

    // ------------------------------------------------------------------ retour arrière : écran précédent, puis quitter
    @Override
    public void onBackPressed() {
        web.evaluateJavascript("window.__retour ? window.__retour() : false", r -> {
            if (!"true".equals(r)) finish();
        });
    }

    /** Les écrans demandent un moteur Web récent (Android System WebView ou Chrome à jour). */
    private void verifierWebView() {
        try {
            PackageInfo p = WebView.getCurrentWebViewPackage();
            if (p == null) return;
            int majeure = Integer.parseInt(p.versionName.split("\\.")[0]);
            if (majeure >= WEBVIEW_MINI) return;
            new AlertDialog.Builder(this)
                    .setTitle("Mise à jour nécessaire")
                    .setMessage("Le composant « Android System WebView » de ce téléphone est trop ancien (version " + majeure + ").\n\n"
                            + "Ouvrez le Play Store, cherchez « Android System WebView » (ou « Chrome ») et touchez « Mettre à jour ».")
                    .setPositiveButton("Ouvrir le Play Store", (d, w) -> {
                        try { startActivity(new Intent(Intent.ACTION_VIEW, Uri.parse("market://details?id=com.google.android.webview"))); } catch (Exception ignore) { /* pas de Play Store */ }
                    })
                    .setNegativeButton("Plus tard", null)
                    .show();
        } catch (Exception ignore) { /* version illisible : on continue */ }
    }

    @Override
    protected void onDestroy() {
        if (web != null) web.destroy();
        super.onDestroy();
    }
}
