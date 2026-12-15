package app.tilawa;

import android.Manifest;
import android.app.Activity;
import android.content.Intent;
import android.content.pm.PackageManager;
import android.os.Bundle;
import android.speech.RecognitionListener;
import android.speech.RecognizerIntent;
import android.speech.SpeechRecognizer;
import android.webkit.JavascriptInterface;
import android.webkit.WebSettings;
import android.webkit.WebView;
import android.webkit.WebViewClient;
import org.json.JSONObject;
import java.util.ArrayList;

public class MainActivity extends Activity {
    private WebView web;
    private SpeechRecognizer sr;
    private boolean want = false;

    @Override
    protected void onCreate(Bundle b) {
        super.onCreate(b);
        web = new WebView(this);
        web.setBackgroundColor(0xFF0E2A2B);
        setContentView(web);
        WebSettings s = web.getSettings();
        s.setJavaScriptEnabled(true);
        s.setDomStorageEnabled(true);
        web.setWebViewClient(new WebViewClient());
        web.addJavascriptInterface(new Bridge(), "Native");
        web.loadUrl("file:///android_asset/index.html");
    }

    class Bridge {
        @JavascriptInterface public void start() { runOnUiThread(() -> begin()); }
        @JavascriptInterface public void stop() { runOnUiThread(() -> end()); }
        @JavascriptInterface public void setReminder(int h, int m) {
            getSharedPreferences("tilawa", 0).edit().putBoolean("on", true).putInt("h", h).putInt("m", m).apply();
            ReminderReceiver.schedule(MainActivity.this, h, m);
            runOnUiThread(() -> askNotif());
        }
        @JavascriptInterface public void clearReminder() {
            getSharedPreferences("tilawa", 0).edit().putBoolean("on", false).apply();
            ReminderReceiver.cancel(MainActivity.this);
        }
        @JavascriptInterface public void markDone(String day) {
            getSharedPreferences("tilawa", 0).edit().putString("done", day).apply();
        }
    }

    private void js(String code) { web.evaluateJavascript(code, null); }

    private void begin() {
        want = true;
        if (checkSelfPermission(Manifest.permission.RECORD_AUDIO) != PackageManager.PERMISSION_GRANTED) {
            requestPermissions(new String[]{Manifest.permission.RECORD_AUDIO}, 1);
            return;
        }
        if (!SpeechRecognizer.isRecognitionAvailable(this)) {
            js("window.__speechErr&&__speechErr('unavailable')");
            return;
        }
        if (sr == null) {
            sr = SpeechRecognizer.createSpeechRecognizer(this);
            sr.setRecognitionListener(new RecognitionListener() {
                public void onReadyForSpeech(Bundle p) {}
                public void onBeginningOfSpeech() {}
                public void onRmsChanged(float v) {}
                public void onBufferReceived(byte[] buf) {}
                public void onEndOfSpeech() {}
                public void onEvent(int t, Bundle p) {}
                public void onError(int e) {
                    if (!want) return;
                    if (e == SpeechRecognizer.ERROR_NO_MATCH || e == SpeechRecognizer.ERROR_SPEECH_TIMEOUT || e == SpeechRecognizer.ERROR_RECOGNIZER_BUSY) {
                        js("window.__speechEnd&&__speechEnd()");
                    } else if (e == SpeechRecognizer.ERROR_INSUFFICIENT_PERMISSIONS) {
                        js("window.__speechErr&&__speechErr('perm')");
                    } else {
                        js("window.__speechErr&&__speechErr(" + e + ")");
                    }
                }
                public void onPartialResults(Bundle r) { send(r, false); }
                public void onResults(Bundle r) { send(r, true); }
            });
        }
        Intent i = new Intent(RecognizerIntent.ACTION_RECOGNIZE_SPEECH);
        i.putExtra(RecognizerIntent.EXTRA_LANGUAGE_MODEL, RecognizerIntent.LANGUAGE_MODEL_FREE_FORM);
        i.putExtra(RecognizerIntent.EXTRA_LANGUAGE, "ar-SA");
        i.putExtra(RecognizerIntent.EXTRA_PARTIAL_RESULTS, true);
        sr.startListening(i);
    }

    private void send(Bundle r, boolean last) {
        ArrayList<String> l = r.getStringArrayList(SpeechRecognizer.RESULTS_RECOGNITION);
        if (l != null && !l.isEmpty()) js("window.__speech&&__speech(" + JSONObject.quote(l.get(0)) + ")");
        if (last && want) js("window.__speechEnd&&__speechEnd()");
    }

    private void askNotif() {
        if (android.os.Build.VERSION.SDK_INT >= 33 && checkSelfPermission("android.permission.POST_NOTIFICATIONS") != PackageManager.PERMISSION_GRANTED) {
            requestPermissions(new String[]{"android.permission.POST_NOTIFICATIONS"}, 2);
        }
    }

    private void end() {
        want = false;
        if (sr != null) sr.cancel();
    }

    @Override
    public void onRequestPermissionsResult(int code, String[] perms, int[] res) {
        if (code == 2) return;
        if (res.length > 0 && res[0] == PackageManager.PERMISSION_GRANTED) { if (want) begin(); }
        else js("window.__speechErr&&__speechErr('perm')");
    }

    @Override
    protected void onDestroy() {
        if (sr != null) sr.destroy();
        web.destroy();
        super.onDestroy();
    }
}
