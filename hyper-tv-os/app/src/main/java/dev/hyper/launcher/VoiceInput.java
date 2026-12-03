package dev.hyper.launcher;

import android.content.Context;
import android.content.Intent;
import android.os.Build;
import android.os.Bundle;
import android.speech.RecognitionListener;
import android.speech.RecognizerIntent;
import android.speech.SpeechRecognizer;
import android.util.Log;

import java.util.ArrayList;
import java.util.Locale;

/**
 * Speech to text through the platform recognizer. The on-device engine is used
 * when it can serve the language (no network round trip, nothing leaves the
 * TV); otherwise the TV's default speech service takes over. Words appear as
 * they are heard, and app and show names are passed in to bias the result.
 *
 * Main thread only.
 */
final class VoiceInput {

    interface Listener {
        /** The microphone is open. */
        void listening();
        /** Loudness from 0 to 1. */
        void level(float level);
        void heard(String text, boolean done);
        void failed(String message);
        /** Always last, whatever the outcome. */
        void ended();
    }

    private static final String TAG = "HyperVoice";
    private static boolean onDeviceUnusable;

    private final Context context;
    private final Listener listener;
    private SpeechRecognizer recognizer;
    private ArrayList<String> bias = new ArrayList<>();
    private boolean onDevice;

    VoiceInput(Context c, Listener l) {
        context = c;
        listener = l;
    }

    boolean active() {
        return recognizer != null;
    }

    void start(ArrayList<String> names) {
        stop();
        bias = names;
        boolean local = !onDeviceUnusable && Build.VERSION.SDK_INT >= 33
                && SpeechRecognizer.isOnDeviceRecognitionAvailable(context);
        if (!local && !SpeechRecognizer.isRecognitionAvailable(context)) {
            listener.failed("This TV has no speech service");
            listener.ended();
            return;
        }
        begin(local);
    }

    private void begin(boolean local) {
        onDevice = local;
        recognizer = local && Build.VERSION.SDK_INT >= 33
                ? SpeechRecognizer.createOnDeviceSpeechRecognizer(context)
                : SpeechRecognizer.createSpeechRecognizer(context);
        recognizer.setRecognitionListener(callbacks(recognizer));
        recognizer.startListening(request());
    }

    private Intent request() {
        Intent i = new Intent(RecognizerIntent.ACTION_RECOGNIZE_SPEECH)
                .putExtra(RecognizerIntent.EXTRA_LANGUAGE_MODEL,
                        RecognizerIntent.LANGUAGE_MODEL_WEB_SEARCH)
                .putExtra(RecognizerIntent.EXTRA_LANGUAGE, Locale.getDefault().toLanguageTag())
                .putExtra(RecognizerIntent.EXTRA_PARTIAL_RESULTS, true)
                .putExtra(RecognizerIntent.EXTRA_MAX_RESULTS, 1)
                .putExtra(RecognizerIntent.EXTRA_CALLING_PACKAGE, context.getPackageName());
        if (Build.VERSION.SDK_INT >= 33)
            i.putStringArrayListExtra(RecognizerIntent.EXTRA_BIASING_STRINGS, bias);
        return i;
    }

    void stop() {
        if (recognizer == null) return;
        SpeechRecognizer old = recognizer;
        recognizer = null;
        old.cancel();
        old.destroy();
    }

    /** The session ended by itself: release it without cancelling. */
    private void finish() {
        if (recognizer != null) recognizer.destroy();
        recognizer = null;
        listener.ended();
    }

    private RecognitionListener callbacks(SpeechRecognizer owner) {
        return new RecognitionListener() {
            /** Late callbacks from a cancelled session are ignored. */
            private boolean stale() {
                return owner != recognizer;
            }

            @Override public void onReadyForSpeech(Bundle b) {
                if (!stale()) listener.listening();
            }

            @Override public void onRmsChanged(float db) {
                if (!stale()) listener.level(Math.max(0, Math.min(1, (db + 2f) / 12f)));
            }

            @Override public void onPartialResults(Bundle b) {
                String text = first(b);
                if (!stale() && !text.isEmpty()) listener.heard(text, false);
            }

            @Override public void onResults(Bundle b) {
                if (stale()) return;
                String text = first(b);
                if (text.isEmpty()) listener.failed("Didn't catch that");
                else listener.heard(text, true);
                finish();
            }

            @Override public void onError(int error) {
                if (stale()) return;
                Log.i(TAG, "error " + error + (onDevice ? " on-device" : " system"));
                // 12 and 13: the on-device engine lacks this language.
                if (onDevice && error != SpeechRecognizer.ERROR_NO_MATCH
                        && error != SpeechRecognizer.ERROR_SPEECH_TIMEOUT
                        && error != SpeechRecognizer.ERROR_INSUFFICIENT_PERMISSIONS) {
                    if (error == 13 && Build.VERSION.SDK_INT >= 33)
                        owner.triggerModelDownload(request());
                    else onDeviceUnusable = true;
                    recognizer = null;
                    owner.destroy();
                    if (SpeechRecognizer.isRecognitionAvailable(context)) {
                        begin(false);
                        return;
                    }
                }
                listener.failed(message(error));
                finish();
            }

            @Override public void onBeginningOfSpeech() {}
            @Override public void onEndOfSpeech() {}
            @Override public void onBufferReceived(byte[] buffer) {}
            @Override public void onEvent(int type, Bundle params) {}
        };
    }

    private static String first(Bundle b) {
        ArrayList<String> all = b.getStringArrayList(SpeechRecognizer.RESULTS_RECOGNITION);
        return all == null || all.isEmpty() || all.get(0) == null ? "" : all.get(0).trim();
    }

    private static String message(int error) {
        switch (error) {
            case SpeechRecognizer.ERROR_NO_MATCH:
            case SpeechRecognizer.ERROR_SPEECH_TIMEOUT:
                return "Didn't hear anything. Check the TV's mic switch";
            case SpeechRecognizer.ERROR_NETWORK:
            case SpeechRecognizer.ERROR_NETWORK_TIMEOUT:
                return "Voice search needs a network connection";
            case SpeechRecognizer.ERROR_AUDIO:
                return "The microphone isn't available";
            case SpeechRecognizer.ERROR_INSUFFICIENT_PERMISSIONS:
                return "Allow the microphone for Hyper TV OS and Speech Services";
            case SpeechRecognizer.ERROR_RECOGNIZER_BUSY:
                return "Speech service is busy. Try again";
            default:
                return "Voice search failed (code " + error + ")";
        }
    }
}
