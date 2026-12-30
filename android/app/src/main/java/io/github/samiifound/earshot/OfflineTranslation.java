package io.github.samiifound.earshot;

import com.google.mlkit.common.model.DownloadConditions;
import com.google.mlkit.nl.translate.TranslateLanguage;
import com.google.mlkit.nl.translate.Translation;
import com.google.mlkit.nl.translate.Translator;
import com.google.mlkit.nl.translate.TranslatorOptions;
import java.util.function.Consumer;

/** One explicit download or local translation at a time. Keep model loading off startup. */
final class OfflineTranslation {
    private Translator pending;
    boolean start(String from, String to, String phrase, boolean download, Consumer<String> result) {
        if (pending != null || from.equals(to) || !TranslateLanguage.getAllLanguages().contains(from)
                || !TranslateLanguage.getAllLanguages().contains(to) || phrase.length()>1000
                || (!download && phrase.trim().isEmpty())) return false;
        try {
            Translator client = Translation.getClient(new TranslatorOptions.Builder()
                    .setSourceLanguage(from).setTargetLanguage(to).build());
            pending = client;
            if (download) {
                client.downloadModelIfNeeded(new DownloadConditions.Builder().requireWifi().build())
                    .addOnCompleteListener(task -> finish(client, result, task.isSuccessful()
                            ? "Languages ready for offline use." : "Download failed. Check Wi-Fi and storage."));
            } else {
                client.translate(phrase).addOnCompleteListener(task -> finish(client,result,
                        task.isSuccessful() ? task.getResult() : "Translation unavailable. Download both languages first."));
            }
            return true;
        } catch (RuntimeException unavailable) {
            close();
            return false;
        }
    }
    private void finish(Translator client, Consumer<String> result, String text) {
        if (pending != client) return;
        close();
        result.accept(text);
    }
    void close() {
        if (pending != null) pending.close();
        pending = null;
    }
}
