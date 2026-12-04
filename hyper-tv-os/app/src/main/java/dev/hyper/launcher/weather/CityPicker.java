package dev.hyper.launcher.weather;

import android.app.Activity;
import android.app.AlertDialog;
import android.os.Handler;
import android.os.Looper;
import android.text.InputType;
import android.view.inputmethod.EditorInfo;
import android.widget.EditText;
import android.widget.Toast;

import java.util.ArrayList;
import java.util.List;

/** Lets the user name their town when the network's location guess is wrong. */
public final class CityPicker {

    private CityPicker() {}

    /** {@code changed} runs after the location was set or returned to automatic. */
    public static void show(Activity a, Runnable changed) {
        EditText name = new EditText(a);
        name.setHint("Town or city");
        name.setSingleLine(true);
        name.setInputType(InputType.TYPE_CLASS_TEXT | InputType.TYPE_TEXT_FLAG_CAP_WORDS);
        name.setImeOptions(EditorInfo.IME_ACTION_SEARCH);
        AlertDialog dialog = new AlertDialog.Builder(a,
                android.R.style.Theme_DeviceDefault_Dialog_Alert)
                .setTitle("Weather location")
                .setView(name)
                .setPositiveButton("Search", (d, w) -> search(a, text(name), changed))
                .setNeutralButton("Automatic", (d, w) -> {
                    WeatherRepository.useAutomatic(a);
                    changed.run();
                })
                .setNegativeButton("Cancel", null)
                .create();
        name.setOnEditorActionListener((v, action, event) -> {
            if (action != EditorInfo.IME_ACTION_SEARCH) return false;
            dialog.dismiss();
            search(a, text(name), changed);
            return true;
        });
        dialog.show();
        name.requestFocus();
    }

    private static String text(EditText e) {
        return e.getText().toString().trim();
    }

    private static void search(Activity a, String query, Runnable changed) {
        if (query.length() < 2) {
            toast(a, "Type at least two letters");
            return;
        }
        Handler main = new Handler(Looper.getMainLooper());
        new Thread(() -> {
            List<WeatherRepository.Place> found = new ArrayList<>();
            boolean failed = false;
            try {
                found = WeatherRepository.search(query);
            } catch (Exception e) {
                failed = true;
            }
            List<WeatherRepository.Place> places = found;
            boolean offline = failed;
            main.post(() -> {
                if (a.isFinishing() || a.isDestroyed()) return;
                if (places.isEmpty()) {
                    toast(a, offline ? "Couldn't search. Check the network."
                            : "No place called “" + query + "”");
                    return;
                }
                CharSequence[] labels = new CharSequence[places.size()];
                for (int i = 0; i < labels.length; i++) labels[i] = places.get(i).label;
                new AlertDialog.Builder(a, android.R.style.Theme_DeviceDefault_Dialog_Alert)
                        .setTitle("Choose your place")
                        .setItems(labels, (d, which) -> {
                            WeatherRepository.use(a, places.get(which));
                            changed.run();
                        })
                        .setNegativeButton("Cancel", null)
                        .show();
            });
        }, "city-search").start();
    }

    private static void toast(Activity a, String message) {
        Toast.makeText(a, message, Toast.LENGTH_LONG).show();
    }
}
