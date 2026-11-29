package ru.smu.employee;

import android.content.Context;
import android.webkit.JavascriptInterface;

import org.json.JSONArray;

import java.util.ArrayList;
import java.util.List;

/** window.SMUmApp на сайте: сайт сообщает, кто вошёл и что сотрудник уже видел. */
final class AppBridge {
    private final Context context;
    private final NotifyStore store;

    AppBridge(Context context) {
        this.context = context.getApplicationContext();
        this.store = new NotifyStore(context);
    }

    @JavascriptInterface
    public void setSession(String scriptUrl, String employeeId) {
        if (scriptUrl == null || scriptUrl.isEmpty() || employeeId == null || employeeId.isEmpty()) return;
        store.setSession(scriptUrl, employeeId);
        CheckWorker.schedule(context);
    }

    @JavascriptInterface
    public void clearSession() {
        store.clearSession();
        Notifications.cancel(context);
        CheckWorker.cancel(context);
    }

    @JavascriptInterface
    public void markSeen(String messageIdsJson, String announcementIdsJson) {
        store.addSeen(parse(messageIdsJson), parse(announcementIdsJson));
        // Сайт уже загрузил данные — старое не должно прийти уведомлением при первой проверке
        store.setBaselineDone();
    }

    private static List<String> parse(String json) {
        List<String> ids = new ArrayList<>();
        try {
            JSONArray array = new JSONArray(json);
            for (int i = 0; i < array.length(); i++) ids.add(array.optString(i));
        } catch (Exception ignored) {
        }
        return ids;
    }
}
