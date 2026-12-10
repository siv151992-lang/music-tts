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
import java.util.List;
import java.util.Locale;

public class MainActivity extends AppCompatActivity implements TextToSpeech.OnInitListener {

    private ListenableFuture<MediaController> controllerFuture;
    private MediaController controller;
    private TextToSpeech tts;
    private boolean ttsReady = false;
    private TextView nowPlaying;

    private final String[] names = {"English (India)", "Hindi", "Tamil"};
    private final Locale[] locales = {
            new Locale("en", "IN"), new Locale("hi", "IN"), new Locale("ta", "IN")};
    private Locale current = locales[0];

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

        Spinner lang = new Spinner(this);
        lang.setAdapter(new ArrayAdapter<>(this,
                android.R.layout.simple_spinner_dropdown_item, names));
        lang.setOnItemSelectedListener(new AdapterView.OnItemSelectedListener() {
            @Override public void onItemSelected(AdapterView<?> a, View v, int pos, long id) {
                current = locales[pos];
            }
            @Override public void onNothingSelected(AdapterView<?> a) { }
        });

        EditText input = new EditText(this);
        input.setHint("Type text to speak");

        Button speak = new Button(this);
        speak.setText("Speak");
        speak.setOnClickListener(v -> speak(input.getText().toString().trim()));

        root.addView(nowPlaying);
        root.addView(pick);
        root.addView(controls);
        root.addView(lang);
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
    }

    private void speak(String text) {
        if (!ttsReady || text.isEmpty()) return;
        int r = tts.setLanguage(current);
        if (r == TextToSpeech.LANG_MISSING_DATA || r == TextToSpeech.LANG_NOT_SUPPORTED) {
            Toast.makeText(this, "Install the voice data for this language", Toast.LENGTH_LONG).show();
            startActivity(new Intent(TextToSpeech.Engine.ACTION_INSTALL_TTS_DATA));
            return;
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
