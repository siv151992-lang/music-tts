package com.example.musictts;

import android.Manifest;
import android.content.ComponentName;
import android.content.Intent;
import android.database.Cursor;
import android.net.Uri;
import android.os.Build;
import android.os.Bundle;
import android.provider.OpenableColumns;
import android.speech.tts.TextToSpeech;
import android.speech.tts.UtteranceProgressListener;
import android.speech.tts.Voice;
import android.view.View;
import android.widget.AdapterView;
import android.widget.ArrayAdapter;
import android.widget.Button;
import android.widget.EditText;
import android.widget.LinearLayout;
import android.widget.Spinner;
import android.widget.TextView;
import android.widget.Toast;

import androidx.activity.result.ActivityResultLauncher;
import androidx.activity.result.contract.ActivityResultContracts;
import androidx.appcompat.app.AppCompatActivity;
import androidx.core.content.ContextCompat;
import androidx.media3.common.MediaItem;
import androidx.media3.common.MediaMetadata;
import androidx.media3.common.Player;
import androidx.media3.session.MediaController;
import androidx.media3.session.SessionToken;

import com.google.common.util.concurrent.ListenableFuture;

import java.util.ArrayList;
import java.util.Collections;
import java.util.List;
import java.util.Locale;
import java.util.Set;

public class MainActivity extends AppCompatActivity implements TextToSpeech.OnInitListener {

    private ListenableFuture<MediaController> controllerFuture;
    private MediaController controller;
    private TextToSpeech tts;
    private boolean ttsReady = false;
    private TextView nowPlaying;
    private Spinner voiceSpinner;

    private final String[] names = {"English (India)", "Hindi", "Tamil"};
    private final Locale[] locales = {
            new Locale("en", "IN"), new Locale("hi", "IN"), new Locale("ta", "IN")};
    private final String[] samples = {
            "Hello, this is a sample of this voice.",
            "\u0928\u092e\u0938\u094d\u0924\u0947, \u092f\u0939 \u0906\u0935\u093e\u091c\u093c \u0915\u093e \u0928\u092e\u0942\u0928\u093e \u0939\u0948\u0964",
            "\u0bb5\u0ba3\u0b95\u0bcd\u0b95\u0bae\u0bcd, \u0b87\u0ba4\u0bc1 \u0b92\u0bb0\u0bc1 \u0b95\u0bc1\u0bb0\u0bb2\u0bcd \u0bae\u0bc1\u0ba9\u0bcd\u0ba9\u0bcb\u0b9f\u0bcd\u0b9f\u0bae\u0bcd."};
    private int langIndex = 0;
    private final List<Voice> voiceList = new ArrayList<>();
    private int voiceIndex = 0;

    private final ActivityResultLauncher<String> notifPermission =
            registerForActivityResult(new ActivityResultContracts.RequestPermission(), granted -> { });

    private final ActivityResultLauncher<String[]> picker = registerForActivityResult(
            new ActivityResultContracts.OpenMultipleDocuments(), uris -> {
                if (uris == null || uris.isEmpty() || controller == null) return;
                List<MediaItem> items = new ArrayList<>();
                for (Uri u : uris) {
                    items.add(new MediaItem.Builder()
                            .setUri(u)
                            .setMediaId(u.toString())
                            .setRequestMetadata(new MediaItem.RequestMetadata.Builder()
                                    .setMediaUri(u).build())
                            .setMediaMetadata(new MediaMetadata.Builder()
                                    .setTitle(nameOf(u)).build())
                            .build());
                }
                controller.setMediaItems(items);
                controller.prepare();
                controller.play();
            });

    private String nameOf(Uri u) {
        try (Cursor c = getContentResolver().query(u, null, null, null, null)) {
            if (c != null && c.moveToFirst()) {
                int i = c.getColumnIndex(OpenableColumns.DISPLAY_NAME);
                if (i >= 0) return c.getString(i);
            }
        } catch (Exception ignored) { }
        return "Track";
    }

    @Override
    protected void onCreate(Bundle savedInstanceState) {
        super.onCreate(savedInstanceState);

        if (Build.VERSION.SDK_INT >= 33) {
            notifPermission.launch(Manifest.permission.POST_NOTIFICATIONS);
        }

        tts = new TextToSpeech(this, this);

        LinearLayout root = new LinearLayout(this);
        root.setOrientation(LinearLayout.VERTICAL);
        int p = (int) (16 * getResources().getDisplayMetrics().density);
        root.setPadding(p, p, p, p);

        nowPlaying = new TextView(this);
        nowPlaying.setTextSize(18);
        nowPlaying.setText("No songs loaded");

        Button pick = new Button(this);
        pick.setText("Pick songs");
        pick.setOnClickListener(v -> picker.launch(new String[]{"audio/*"}));

        LinearLayout controls = new LinearLayout(this);
        controls.setOrientation(LinearLayout.HORIZONTAL);
        Button prev = new Button(this);
        prev.setText("Prev");
        Button play = new Button(this);
        play.setText("Play/Pause");
        Button next = new Button(this);
        next.setText("Next");
        controls.addView(prev);
        controls.addView(play);
        controls.addView(next);
        prev.setOnClickListener(v -> { if (controller != null) controller.seekToPreviousMediaItem(); });
        next.setOnClickListener(v -> { if (controller != null) controller.seekToNextMediaItem(); });
        play.setOnClickListener(v -> {
            if (controller == null) return;
            if (controller.isPlaying()) controller.pause(); else controller.play();
        });

        TextView langLabel = new TextView(this);
        langLabel.setText("Language");
        Spinner lang = new Spinner(this);
        lang.setAdapter(new ArrayAdapter<>(this,
                android.R.layout.simple_spinner_dropdown_item, names));
        lang.setOnItemSelectedListener(new AdapterView.OnItemSelectedListener() {
            @Override public void onItemSelected(AdapterView<?> a, View v, int pos, long id) {
                langIndex = pos;
                refreshVoices();
            }
            @Override public void onNothingSelected(AdapterView<?> a) { }
        });

        TextView voiceLabel = new TextView(this);
        voiceLabel.setText("Voice (try each one: Indian male and female voices are listed here)");
        voiceSpinner = new Spinner(this);
        voiceSpinner.setOnItemSelectedListener(new AdapterView.OnItemSelectedListener() {
            @Override public void onItemSelected(AdapterView<?> a, View v, int pos, long id) {
                voiceIndex = pos;
            }
            @Override public void onNothingSelected(AdapterView<?> a) { }
        });

        Button test = new Button(this);
        test.setText("Test this voice");
        test.setOnClickListener(v -> speakText(samples[langIndex]));

        EditText input = new EditText(this);
        input.setHint("Type text to speak");

        Button speak = new Button(this);
        speak.setText("Speak");
        speak.setOnClickListener(v -> speakText(input.getText().toString().trim()));

        root.addView(nowPlaying);
        root.addView(pick);
        root.addView(controls);
        root.addView(langLabel);
        root.addView(lang);
        root.addView(voiceLabel);
        root.addView(voiceSpinner);
        root.addView(test);
        root.addView(input);
        root.addView(speak);
        setContentView(root);
    }

    @Override
    protected void onStart() {
        super.onStart();
        SessionToken token = new SessionToken(this,
                new ComponentName(this, PlaybackService.class));
        controllerFuture = new MediaController.Builder(this, token).buildAsync();
        controllerFuture.addListener(() -> {
            try {
                controller = controllerFuture.get();
                controller.addListener(new Player.Listener() {
                    @Override
                    public void onMediaMetadataChanged(MediaMetadata m) {
                        if (m.title != null) nowPlaying.setText(m.title);
                    }
                });
                if (controller.getMediaMetadata().title != null) {
                    nowPlaying.setText(controller.getMediaMetadata().title);
                }
            } catch (Exception e) {
                Toast.makeText(this, "Player service failed", Toast.LENGTH_LONG).show();
            }
        }, ContextCompat.getMainExecutor(this));
    }

    @Override
    protected void onStop() {
        if (controllerFuture != null) {
            MediaController.releaseFuture(controllerFuture);
            controller = null;
        }
        super.onStop();
    }

    @Override
    public void onInit(int status) {
        ttsReady = (status == TextToSpeech.SUCCESS);
        if (!ttsReady) return;
        tts.setSpeechRate(0.95f);
        tts.setOnUtteranceProgressListener(new UtteranceProgressListener() {
            @Override public void onStart(String id) {
                runOnUiThread(() -> { if (controller != null) controller.setVolume(0.25f); });
            }
            @Override public void onDone(String id) {
                runOnUiThread(() -> { if (controller != null) controller.setVolume(1f); });
            }
            @Override public void onError(String id) {
                runOnUiThread(() -> { if (controller != null) controller.setVolume(1f); });
            }
        });
        refreshVoices();
    }

    // Fill the voice dropdown with every installed Indian voice for the chosen language
    private void refreshVoices() {
        if (!ttsReady || voiceSpinner == null) return;
        voiceList.clear();
        List<String> labels = new ArrayList<>();
        try {
            Set<Voice> all = tts.getVoices();
            if (all != null) {
                String lang = locales[langIndex].getLanguage();
                List<Voice> found = new ArrayList<>();
                for (Voice v : all) {
                    Locale l = v.getLocale();
                    if (l != null && l.getLanguage().equals(lang) && "IN".equalsIgnoreCase(l.getCountry())) {
                        found.add(v);
                    }
                }
                Collections.sort(found, (a, b) -> a.getName().compareTo(b.getName()));
                voiceList.addAll(found);
            }
        } catch (Exception ignored) { }

        int n = 1;
        for (Voice v : voiceList) {
            labels.add("Voice " + n + (v.isNetworkConnectionRequired() ? " (online)" : " (offline)")
                    + " - " + v.getName());
            n++;
        }
        if (labels.isEmpty()) labels.add("Default voice (none found - install voice data)");
        voiceSpinner.setAdapter(new ArrayAdapter<>(this,
                android.R.layout.simple_spinner_dropdown_item, labels));
        voiceIndex = 0;
    }

    private void speakText(String text) {
        if (!ttsReady || text.isEmpty()) return;
        int r = tts.setLanguage(locales[langIndex]);
        if (r == TextToSpeech.LANG_MISSING_DATA || r == TextToSpeech.LANG_NOT_SUPPORTED) {
            Toast.makeText(this, "Install the voice data for this language", Toast.LENGTH_LONG).show();
            startActivity(new Intent(TextToSpeech.Engine.ACTION_INSTALL_TTS_DATA));
            return;
        }
        if (voiceIndex >= 0 && voiceIndex < voiceList.size()) {
            tts.setVoice(voiceList.get(voiceIndex));
        }
        tts.speak(text, TextToSpeech.QUEUE_FLUSH, null, "utt1");
    }

    @Override
    protected void onDestroy() {
        if (tts != null) {
            tts.stop();
            tts.shutdown();
        }
        super.onDestroy();
    }
}
