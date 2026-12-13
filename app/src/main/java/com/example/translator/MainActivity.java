package com.example.translator;

import android.Manifest;
import android.app.Activity;
import android.content.pm.PackageManager;
import android.os.Bundle;
import android.view.WindowManager;
import android.widget.*;
import com.google.mlkit.nl.translate.*;
import org.json.JSONObject;
import org.vosk.Model;
import org.vosk.Recognizer;
import org.vosk.android.*;

public class MainActivity extends Activity implements RecognitionListener {
    private TextView status, liveEn, liveZh;
    private LinearLayout history;
    private ScrollView scroll;
    private Button button;
    private Translator translator;
    private Model model;
    private Recognizer recognizer;
    private SpeechService speech;
    private boolean translatorReady, busy;
    private int sentence;

    @Override
    protected void onCreate(Bundle b) {
        super.onCreate(b);
        getWindow().addFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON);
        LinearLayout root = new LinearLayout(this);
        root.setOrientation(LinearLayout.VERTICAL);
        root.setPadding(32, 32, 32, 32);
        status = text(root, 14);
        scroll = new ScrollView(this);
        history = new LinearLayout(this);
        history.setOrientation(LinearLayout.VERTICAL);
        scroll.addView(history);
        root.addView(scroll, new LinearLayout.LayoutParams(-1, 0, 1));
        liveEn = text(root, 18);
        liveZh = text(root, 22);
        button = new Button(this);
        button.setText("开始");
        button.setEnabled(false);
        button.setOnClickListener(v -> toggle());
        root.addView(button);
        setContentView(root);

        translator = Translation.getClient(new TranslatorOptions.Builder()
                .setSourceLanguage(TranslateLanguage.ENGLISH)
                .setTargetLanguage(TranslateLanguage.CHINESE).build());
        prepareTranslator();
        status.setText("正在加载模型…");
        StorageService.unpack(this, "model-en-us", "model",
                m -> { model = m; updateReady(); },
                e -> status.setText("语音模型加载失败：" + e.getMessage()));
    }

    private void prepareTranslator() {
        translator.downloadModelIfNeeded()
                .addOnSuccessListener(x -> { translatorReady = true; updateReady(); })
                .addOnFailureListener(e ->
                        status.setText("首次使用需联网下载中文翻译模型，联网后重新打开 App。\n" + e.getMessage()));
    }

    private void updateReady() {
        if (model != null && translatorReady) {
            button.setEnabled(true);
            status.setText("就绪（可断网使用）");
        }
    }

    private TextView text(LinearLayout parent, int size) {
        TextView t = new TextView(this);
        t.setTextSize(size);
        t.setPadding(0, 8, 0, 8);
        parent.addView(t);
        return t;
    }

    private void toggle() {
        if (speech != null) { stop(); return; }
        if (checkSelfPermission(Manifest.permission.RECORD_AUDIO) != PackageManager.PERMISSION_GRANTED) {
            requestPermissions(new String[]{Manifest.permission.RECORD_AUDIO}, 1);
            return;
        }
        try {
            recognizer = new Recognizer(model, 16000f);
            speech = new SpeechService(recognizer, 16000f);
            speech.startListening(this);
            button.setText("停止");
            status.setText("正在听…");
        } catch (Exception e) {
            status.setText("无法打开麦克风：" + e.getMessage());
        }
    }

    private void stop() {
        if (speech == null) return;
        speech.stop();
        speech.shutdown();
        speech = null;
        recognizer.close();
        button.setText("开始");
        status.setText("已停止");
    }

    @Override
    public void onRequestPermissionsResult(int code, String[] p, int[] r) {
        if (r.length > 0 && r[0] == PackageManager.PERMISSION_GRANTED) toggle();
        else status.setText("需要麦克风权限");
    }

    private String field(String json, String key) {
        try { return new JSONObject(json).optString(key).trim(); }
        catch (Exception e) { return ""; }
    }

    @Override
    public void onPartialResult(String json) {
        String en = field(json, "partial");
        if (en.isEmpty()) return;
        liveEn.setText(en);
        if (busy) return;
        busy = true;
        int id = sentence;
        translator.translate(en)
                .addOnSuccessListener(zh -> { if (id == sentence) liveZh.setText(zh); })
                .addOnCompleteListener(t -> busy = false);
    }

    @Override
    public void onResult(String json) {
        String en = field(json, "text");
        if (en.isEmpty()) return;
        sentence++;
        liveEn.setText("");
        liveZh.setText("");
        text(history, 16).setText(en);
        TextView zhView = text(history, 22);
        zhView.setText("翻译中…");
        translator.translate(en)
                .addOnSuccessListener(zh -> { zhView.setText(zh); toBottom(); })
                .addOnFailureListener(e -> zhView.setText("翻译失败"));
        toBottom();
    }

    private void toBottom() {
        scroll.post(() -> scroll.fullScroll(ScrollView.FOCUS_DOWN));
    }

    @Override public void onFinalResult(String json) { onResult(json); }
    @Override public void onError(Exception e) { stop(); status.setText("识别出错：" + e.getMessage()); }
    @Override public void onTimeout() { stop(); }

    @Override protected void onPause() { super.onPause(); stop(); }

    @Override
    protected void onDestroy() {
        super.onDestroy();
        translator.close();
        if (model != null) model.close();
    }
}
