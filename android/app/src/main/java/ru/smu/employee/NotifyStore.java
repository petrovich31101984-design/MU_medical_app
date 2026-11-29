package ru.smu.employee;

import android.content.Context;
import android.content.SharedPreferences;

import java.util.ArrayList;
import java.util.Collection;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Set;

/** Что нужно фоновой проверке: адрес базы, вошедший сотрудник и уже показанные сообщения/объявления. */
final class NotifyStore {
    private static final String PREFS = "smu_notify";
    private static final int MAX_IDS = 1000; // храним последние ID, чтобы список не рос бесконечно

    private final SharedPreferences prefs;

    NotifyStore(Context context) {
        prefs = context.getApplicationContext().getSharedPreferences(PREFS, Context.MODE_PRIVATE);
    }

    String scriptUrl() { return prefs.getString("scriptUrl", ""); }
    String employeeId() { return prefs.getString("employeeId", ""); }

    synchronized void setSession(String scriptUrl, String employeeId) {
        boolean sameEmployee = employeeId.equals(employeeId());
        SharedPreferences.Editor editor = prefs.edit()
                .putString("scriptUrl", scriptUrl)
                .putString("employeeId", employeeId);
        if (!sameEmployee) {
            // Другой сотрудник — его старые сообщения не должны прийти уведомлением
            editor.remove("seenMessages").remove("seenAnnouncements").putInt("pending", 0)
                    .putBoolean("baselineDone", false);
        }
        editor.apply();
    }

    synchronized void clearSession() {
        prefs.edit().clear().apply();
    }

    /** Первая проверка после входа только запоминает текущее, не уведомляя о старом */
    boolean baselineDone() { return prefs.getBoolean("baselineDone", false); }
    void setBaselineDone() { prefs.edit().putBoolean("baselineDone", true).apply(); }

    Set<String> seenMessages() { return read("seenMessages"); }
    Set<String> seenAnnouncements() { return read("seenAnnouncements"); }

    synchronized void addSeen(Collection<String> messageIds, Collection<String> announcementIds) {
        prefs.edit()
                .putString("seenMessages", join(merge(read("seenMessages"), messageIds)))
                .putString("seenAnnouncements", join(merge(read("seenAnnouncements"), announcementIds)))
                .apply();
    }

    int pending() { return prefs.getInt("pending", 0); }
    void setPending(int count) { prefs.edit().putInt("pending", count).apply(); }

    private Set<String> read(String key) {
        Set<String> result = new LinkedHashSet<>();
        String raw = prefs.getString(key, "");
        if (raw.isEmpty()) return result;
        for (String id : raw.split("\n")) if (!id.isEmpty()) result.add(id);
        return result;
    }

    private static Set<String> merge(Set<String> current, Collection<String> added) {
        current.removeAll(added);
        current.addAll(added);
        if (current.size() <= MAX_IDS) return current;
        List<String> list = new ArrayList<>(current);
        return new LinkedHashSet<>(list.subList(list.size() - MAX_IDS, list.size()));
    }

    private static String join(Set<String> ids) {
        return String.join("\n", ids);
    }
}
