package com.example.musictts;

import android.Manifest;
import android.content.ComponentName;
import android.content.Context;
import android.content.Intent;
import android.content.SharedPreferences;
import android.database.Cursor;
import android.graphics.Typeface;
import android.graphics.drawable.Drawable;
import android.graphics.drawable.GradientDrawable;
import android.graphics.drawable.LayerDrawable;
import android.graphics.drawable.StateListDrawable;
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
import android.widget.RadioButton;
import android.widget.RadioGroup;
import android.widget.ScrollView;
import android.widget.Spinner;
import android.widget.TextView;
import android.widget.Toast;

import androidx.activity.result.ActivityResultLauncher;
import androidx.activity.result.contract.ActivityResultContracts;
import androidx.appcompat.app.AppCompatActivity;
import androidx.core.content.ContextCompat;
import androidx.media3.common.MediaItem;
import androidx.media3.common.MediaMetadata;
import androidx.media3.common.PlaybackException;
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
    private List<MediaItem> pendingItems;
    private TextToSpeech tts;
    private boolean ttsReady = false;
    private TextView nowPlaying;
    private Spinner voiceSpinner;
    private TextView voiceInfo;
    private SharedPreferences prefs;

    private final String[] names = {"English (India)", "Hindi", "Tamil"};
    private final Locale[] locales = {
            new Locale("en", "IN"), new Locale("hi", "IN"), new Locale("ta", "IN")};
    private final String[] samples = {
            "Hello, this is a sample of this voice.",
            "\u0928\u092e\u0938\u094d\u0924\u0947, \u092f\u0939 \u0906\u0935\u093e\u091c\u093c \u0915\u093e \u0928\u092e\u0942\u0928\u093e \u0939\u0948\u0964",
            "\u0bb5\u0ba3\u0b95\u0bcd\u0b95\u0bae\u0bcd, \u0b87\u0ba4\u0bc1 \u0b92\u0bb0\u0bc1 \u0b95\u0bc1\u0bb0\u0bb2\u0bcd \u0bae\u0bc1\u0ba9\u0bcd\u0ba9\u0bcb\u0b9f\u0bcd\u0b9f\u0bae\u0bcd."};
    private int langIndex = 0;
    private boolean male = false;
    private final List<Voice> voiceList = new ArrayList<>();

    // Accept every audio type, plus files Android labels as ogg/flac/unknown, and audio inside video containers
    private static final String[] AUDIO_TYPES = {
            "audio/*", "application/ogg", "application/x-ogg", "application/flac",
            "application/x-flac", "application/octet-stream", "video/*"};

    private final ActivityResultLauncher<String> notifPermission =
            registerForActivityResult(new ActivityResultContracts.RequestPermission(), granted -> { });

    private final ActivityResultLauncher<String[]> picker = registerForActivityResult(
            new ActivityResultContracts.OpenMultipleDocuments(), uris -> {
                if (uris == null || uris.isEmpty()) return;
                List<MediaItem> items = new ArrayList<>();
                for (Uri u : uris) {
                    try {
                        getContentResolver().takePersistableUriPermission(
                                u, Intent.FLAG_GRANT_READ_URI_PERMISSION);
                    } catch (Exception ignored) { }
                    items.add(new MediaItem.Builder()
                            .setUri(u)
                            .setMediaId(u.toString())
                            .setRequestMetadata(new MediaItem.RequestMetadata.Builder()
                                    .setMediaUri(u).build())
                            .setMediaMetadata(new MediaMetadata.Builder()
                                    .setTitle(nameOf(u)).build())
                            .build());
                }
                playItems(items);
            });

    // Starts the songs now, or as soon as the player connection is ready
    private void playItems(List<MediaItem> items) {
        if (controller == null) {
            pendingItems = items;
            Toast.makeText(this, "Connecting to the player, music starts in a moment",
                    Toast.LENGTH_SHORT).show();
            return;
        }
        controller.setMediaItems(items);
        controller.prepare();
        controller.play();
        Toast.makeText(this, "Loaded " + items.size() + " song(s)", Toast.LENGTH_SHORT).show();
    }

    private String nameOf(Uri u) {
        try (Cursor c = getContentResolver().query(u, null, null, null, null)) {
            if (c != null && c.moveToFirst()) {
                int i = c.getColumnIndex(OpenableColumns.DISPLAY_NAME);
                if (i >= 0) return c.getString(i);
            }
        } catch (Exception ignored) { }
        return "Track";
    }

    // ---------- 3D classic button styling ----------
    private int dp(int v) {
        return (int) (v * getResources().getDisplayMetrics().density + 0.5f);
    }

    private int lighten(int c, float t) {
        int r = (c >> 16) & 0xFF, g = (c >> 8) & 0xFF, b = c & 0xFF;
        r = (int) (r + (255 - r) * t);
        g = (int) (g + (255 - g) * t);
        b = (int) (b + (255 - b) * t);
        return 0xFF000000 | (r << 16) | (g << 8) | b;
    }

    private int darken(int c, float f) {
        int r = (int) (((c >> 16) & 0xFF) * f);
        int g = (int) (((c >> 8) & 0xFF) * f);
        int b = (int) ((c & 0xFF) * f);
        return 0xFF000000 | (r << 16) | (g << 8) | b;
    }

    // A raised key: dark bottom edge plus a glossy face. Pressing pushes the face down.
    private Drawable face3d(int base, boolean pressed) {
        float r = dp(10);
        int depth = dp(5);
        GradientDrawable edge = new GradientDrawable();
        edge.setColor(darken(base, 0.55f));
        edge.setCornerRadius(r);

        GradientDrawable top = new GradientDrawable(GradientDrawable.Orientation.TOP_BOTTOM,
                pressed ? new int[]{base, darken(base, 0.85f)}
                        : new int[]{lighten(base, 0.35f), base});
        top.setCornerRadius(r);
        top.setStroke(dp(1), lighten(base, 0.6f));

        LayerDrawable ld = new LayerDrawable(new Drawable[]{edge, top});
        if (pressed) {
            ld.setLayerInset(1, 0, depth, 0, 0);
        } else {
            ld.setLayerInset(1, 0, 0, 0, depth);
        }
        return ld;
    }

    private void style3d(Button b, int base) {
        StateListDrawable sld = new StateListDrawable();
        sld.addState(new int[]{android.R.attr.state_pressed}, face3d(base, true));
        sld.addState(new int[]{}, face3d(base, false));
        b.setBackground(sld);
        b.setStateListAnimator(null);
        b.setTransformationMethod(null);
        b.setTextColor(0xFFFFFFFF);
        b.setTypeface(Typeface.DEFAULT_BOLD);
        b.setShadowLayer(2f, 0f, 2f, 0x88000000);
        b.setPadding(dp(12), dp(8), dp(12), dp(8) + dp(5));
    }

    private LinearLayout.LayoutParams fullLp() {
        LinearLayout.LayoutParams l = new LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.MATCH_PARENT, LinearLayout.LayoutParams.WRAP_CONTENT);
        l.setMargins(0, dp(6), 0, dp(6));
        return l;
    }

    private LinearLayout.LayoutParams weightLp() {
        LinearLayout.LayoutParams l = new LinearLayout.LayoutParams(
                0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f);
        l.setMargins(dp(3), dp(6), dp(3), dp(6));
        return l;
    }

    private String keyFor(boolean m) {
        return "voice_" + locales[langIndex].getLanguage() + (m ? "_male" : "_female");
    }

    private String voiceKey() {
        return keyFor(male);
    }

    @Override
    protected void onCreate(Bundle savedInstanceState) {
        super.onCreate(savedInstanceState);
        prefs = getSharedPreferences("voices", Context.MODE_PRIVATE);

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
        pick.setOnClickListener(v -> picker.launch(AUDIO_TYPES));

        LinearLayout controls = new LinearLayout(this);
        controls.setOrientation(LinearLayout.HORIZONTAL);
        Button prev = new Button(this);
        prev.setText("Prev");
        Button play = new Button(this);
        play.setText("Play/Pause");
        Button next = new Button(this);
        next.setText("Next");
        controls.addView(prev, weightLp());
        controls.addView(play, weightLp());
        controls.addView(next, weightLp());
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

        TextView genderLabel = new TextView(this);
        genderLabel.setText("Voice type");
        RadioGroup gender = new RadioGroup(this);
        gender.setOrientation(RadioGroup.HORIZONTAL);
        RadioButton rbFemale = new RadioButton(this);
        rbFemale.setText("Female  ");
        rbFemale.setId(View.generateViewId());
        RadioButton rbMale = new RadioButton(this);
        rbMale.setText("Male");
        rbMale.setId(View.generateViewId());
        gender.addView(rbFemale);
        gender.addView(rbMale);
        gender.check(rbFemale.getId());
        gender.setOnCheckedChangeListener((g, checkedId) -> {
            male = (checkedId == rbMale.getId());
            applyGender();
        });

        TextView voiceLabel = new TextView(this);
        voiceLabel.setText("Set up once: choose Female or Male above, pick a voice that sounds right "
                + "below, then tap \"Test and save voice\". After that, just switch Male/Female.");
        voiceInfo = new TextView(this);
        voiceSpinner = new Spinner(this);

        Button test = new Button(this);
        test.setText("Test and save voice");
        test.setOnClickListener(v -> {
            saveCurrentVoice();
            speakText(samples[langIndex]);
        });

        EditText input = new EditText(this);
        input.setHint("Type text to speak");

        Button speak = new Button(this);
        speak.setText("Speak");
        speak.setOnClickListener(v -> speakText(input.getText().toString().trim()));

        style3d(pick, 0xFF2F78C8);
        style3d(prev, 0xFF5B6B7F);
        style3d(play, 0xFF2E9E4F);
        style3d(next, 0xFF5B6B7F);
        style3d(test, 0xFFE08A1E);
        style3d(speak, 0xFF7A4FC8);

        root.addView(nowPlaying);
        root.addView(pick, fullLp());
        root.addView(controls);
        root.addView(langLabel);
        root.addView(lang);
        root.addView(genderLabel);
        root.addView(gender);
        root.addView(voiceLabel);
        root.addView(voiceInfo);
        root.addView(voiceSpinner);
        root.addView(test, fullLp());
        root.addView(input);
        root.addView(speak, fullLp());
        ScrollView scroll = new ScrollView(this);
        scroll.setFillViewport(true);
        scroll.addView(root);
        setContentView(scroll);
        connectController();
    }

    private void connectController() {
        SessionToken token = new SessionToken(this,
                new ComponentName(this, PlaybackService.class));
        controllerFuture = new MediaController.Builder(this, token).buildAsync();
        controllerFuture.addListener(() -> {
            if (isDestroyed()) return;
            try {
                controller = controllerFuture.get();
                controller.addListener(new Player.Listener() {
                    @Override
                    public void onMediaMetadataChanged(MediaMetadata m) {
                        if (m.title != null) nowPlaying.setText(m.title);
                    }

                    @Override
                    public void onPlayerError(PlaybackException error) {
                        Toast.makeText(MainActivity.this,
                                "Can't play this file: " + error.getErrorCodeName()
                                        + " - " + error.getMessage(),
                                Toast.LENGTH_LONG).show();
                    }
                });
                if (controller.getMediaMetadata().title != null) {
                    nowPlaying.setText(controller.getMediaMetadata().title);
                }
                if (pendingItems != null) {
                    List<MediaItem> waiting = pendingItems;
                    pendingItems = null;
                    playItems(waiting);
                }
            } catch (Exception e) {
                Toast.makeText(this, "Player service failed: " + e, Toast.LENGTH_LONG).show();
            }
        }, ContextCompat.getMainExecutor(this));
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
                if (id != null && id.equals(lastUtt)) restoreMusicVolume();
            }
            @Override public void onStop(String id, boolean interrupted) {
                if (id != null && id.equals(lastUtt)) restoreMusicVolume();
            }
            @Override public void onError(String id) {
                restoreMusicVolume();
            }
        });
        refreshVoices();
    }

    // Fill the dropdown with every installed Indian voice for the chosen language
    private void refreshVoices() {
        if (!ttsReady || voiceSpinner == null) return;
        voiceList.clear();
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

        List<String> labels = new ArrayList<>();
        int n = 1;
        for (Voice v : voiceList) {
            labels.add("Voice " + n + (v.isNetworkConnectionRequired() ? " (online)" : " (offline)"));
            n++;
        }
        if (voiceList.size() >= 2) {
            voiceInfo.setText("Indian voices found: " + voiceList.size());
        } else {
            voiceInfo.setText("Only " + voiceList.size() + " Indian voice found, so Male/Female uses "
                    + "pitch change. Install more voice data for a real male and female voice.");
        }
        if (labels.isEmpty()) labels.add("Default voice (none found - install voice data)");
        voiceSpinner.setAdapter(new ArrayAdapter<>(this,
                android.R.layout.simple_spinner_dropdown_item, labels));
        applyGender();
    }

    // Select the voice saved for Male/Female (if any)
    private void applyGender() {
        if (voiceSpinner == null) return;
        String saved = prefs.getString(voiceKey(), null);
        if (saved == null) return;
        for (int i = 0; i < voiceList.size(); i++) {
            if (voiceList.get(i).getName().equals(saved)) {
                voiceSpinner.setSelection(i);
                return;
            }
        }
    }

    private void saveCurrentVoice() {
        int pos = voiceSpinner.getSelectedItemPosition();
        if (pos >= 0 && pos < voiceList.size()) {
            prefs.edit().putString(voiceKey(), voiceList.get(pos).getName()).apply();
            Toast.makeText(this, "Saved as " + (male ? "Male" : "Female")
                    + " voice for " + names[langIndex], Toast.LENGTH_SHORT).show();
        }
    }

    private volatile String lastUtt = "";

    private void restoreMusicVolume() {
        runOnUiThread(() -> { if (controller != null) controller.setVolume(1f); });
    }

    // Long text is split into parts, because the speech engine has a maximum input length
    private void speakInParts(String text) {
        int max = Math.max(500, Math.min(TextToSpeech.getMaxSpeechInputLength(), 3000));
        List<String> parts = new ArrayList<>();
        String rest = text;
        while (rest.length() > max) {
            int cut = rest.lastIndexOf(' ', max);
            if (cut <= 0) cut = max;
            parts.add(rest.substring(0, cut).trim());
            rest = rest.substring(cut).trim();
        }
        if (!rest.isEmpty()) parts.add(rest);
        String stamp = "utt_" + System.nanoTime() + "_";
        lastUtt = stamp + (parts.size() - 1);
        for (int i = 0; i < parts.size(); i++) {
            tts.speak(parts.get(i),
                    i == 0 ? TextToSpeech.QUEUE_FLUSH : TextToSpeech.QUEUE_ADD,
                    null, stamp + i);
        }
    }

    private void speakText(String text) {
        if (!ttsReady || text.isEmpty()) return;
        int r = tts.setLanguage(locales[langIndex]);
        if (r == TextToSpeech.LANG_MISSING_DATA || r == TextToSpeech.LANG_NOT_SUPPORTED) {
            Toast.makeText(this, "Install the voice data for this language", Toast.LENGTH_LONG).show();
            startActivity(new Intent(TextToSpeech.Engine.ACTION_INSTALL_TTS_DATA));
            return;
        }
        String mv = prefs.getString(keyFor(true), null);
        String fv = prefs.getString(keyFor(false), null);
        boolean distinct = mv != null && fv != null && !mv.equals(fv);
        int pos = voiceSpinner.getSelectedItemPosition();
        if (pos >= 0 && pos < voiceList.size()) {
            tts.setVoice(voiceList.get(pos));
        }
        // Two different saved voices: use them as they are.
        // Otherwise shift pitch strongly so Male and Female still sound different.
        tts.setPitch(distinct ? 1.0f : (male ? 0.7f : 1.2f));
        speakInParts(text);
    }

    @Override
    protected void onDestroy() {
        if (controllerFuture != null) {
            MediaController.releaseFuture(controllerFuture);
            controller = null;
        }
        if (tts != null) {
            tts.stop();
            tts.shutdown();
        }
        super.onDestroy();
    }
}
