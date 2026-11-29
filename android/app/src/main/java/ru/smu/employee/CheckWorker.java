package ru.smu.employee;

import android.content.Context;

import androidx.annotation.NonNull;
import androidx.work.Constraints;
import androidx.work.ExistingPeriodicWorkPolicy;
import androidx.work.NetworkType;
import androidx.work.PeriodicWorkRequest;
import androidx.work.WorkManager;
import androidx.work.Worker;
import androidx.work.WorkerParameters;

import org.json.JSONArray;
import org.json.JSONObject;

import java.io.ByteArrayOutputStream;
import java.io.InputStream;
import java.net.HttpURLConnection;
import java.net.URL;
import java.net.URLEncoder;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.List;
import java.util.Set;
import java.util.concurrent.TimeUnit;

/**
 * Фоновая проверка раз в 15 минут (чаще Android не разрешает): новые сообщения сотруднику
 * и новые объявления. Если есть — уведомление, а на иконке приложения счётчик.
 */
public class CheckWorker extends Worker {
    private static final String WORK_NAME = "smu-check";

    public CheckWorker(@NonNull Context context, @NonNull WorkerParameters params) {
        super(context, params);
    }

    static void schedule(Context context) {
        PeriodicWorkRequest request = new PeriodicWorkRequest.Builder(CheckWorker.class, 15, TimeUnit.MINUTES)
                .setConstraints(new Constraints.Builder().setRequiredNetworkType(NetworkType.CONNECTED).build())
                .build();
        WorkManager.getInstance(context).enqueueUniquePeriodicWork(WORK_NAME, ExistingPeriodicWorkPolicy.KEEP, request);
    }

    static void cancel(Context context) {
        WorkManager.getInstance(context).cancelUniqueWork(WORK_NAME);
    }

    @NonNull
    @Override
    public Result doWork() {
        Context context = getApplicationContext();
        NotifyStore store = new NotifyStore(context);
        String scriptUrl = store.scriptUrl();
        String employeeId = store.employeeId();
        if (scriptUrl.isEmpty() || employeeId.isEmpty()) return Result.success();

        try {
            String sep = scriptUrl.contains("?") ? "&" : "?";
            JSONArray messages = new JSONArray(get(scriptUrl + sep + "action=getEmployeeMessages&employeeId="
                    + URLEncoder.encode(employeeId, "UTF-8")));
            JSONArray announcements = new JSONArray(get(scriptUrl + sep + "action=getAnnouncements"));

            Set<String> seenMessages = store.seenMessages();
            Set<String> seenAnnouncements = store.seenAnnouncements();
            List<String> newMessages = new ArrayList<>();
            List<String> newAnnouncements = new ArrayList<>();
            boolean fromManager = false;
            boolean fromStore = false;
            String lastText = "";

            for (int i = 0; i < messages.length(); i++) {
                JSONObject m = messages.optJSONObject(i);
                if (m == null) continue;
                String id = m.optString("id");
                if (id.isEmpty() || !employeeId.trim().equals(m.optString("toId").trim())) continue;
                if (m.optBoolean("read", false) || seenMessages.contains(id)) continue;
                newMessages.add(id);
                String from = m.optString("fromId");
                if ("MGR".equals(from)) fromManager = true;
                if ("STORE".equals(from)) fromStore = true;
                lastText = m.optString("text");
            }

            String lastTitle = "";
            for (int i = 0; i < announcements.length(); i++) {
                JSONObject a = announcements.optJSONObject(i);
                if (a == null) continue;
                String id = first(a, "id", "ID");
                if (id.isEmpty() || "smu-decor".equals(id) || !isActive(a) || seenAnnouncements.contains(id)) continue;
                newAnnouncements.add(id);
                lastTitle = first(a, "title", "Заголовок");
                if (lastTitle.isEmpty()) lastTitle = first(a, "text", "Текст");
            }

            store.addSeen(newMessages, newAnnouncements);
            if (!store.baselineDone()) {
                // Первая проверка после входа: всё нынешнее сотрудник уже видел в приложении
                store.setBaselineDone();
                return Result.success();
            }
            int added = newMessages.size() + newAnnouncements.size();
            if (added == 0 || MainActivity.isVisible) return Result.success();

            int total = store.pending() + added;
            store.setPending(total);
            Notifications.show(context, total, title(newMessages.size(), newAnnouncements.size()),
                    text(newMessages.size(), fromManager, fromStore, lastText, newAnnouncements.size(), lastTitle));
            return Result.success();
        } catch (Exception e) {
            return Result.retry();
        }
    }

    private static boolean isActive(JSONObject a) {
        for (String key : new String[]{"active", "Активно"}) {
            Object v = a.opt(key);
            if (Boolean.TRUE.equals(v)) return true;
            if (v != null) {
                String s = v.toString().trim();
                if ("ДА".equalsIgnoreCase(s) || "true".equals(s)) return true;
            }
        }
        return false;
    }

    private static String first(JSONObject o, String... keys) {
        for (String key : keys) {
            String v = o.optString(key, "").trim();
            if (!v.isEmpty() && !"null".equals(v)) return v;
        }
        return "";
    }

    private static String title(int messages, int announcements) {
        if (messages > 0 && announcements > 0) return "Новые сообщения и объявления";
        if (messages > 0) return messages == 1 ? "Новое сообщение" : "Новые сообщения: " + messages;
        return announcements == 1 ? "Новое объявление" : "Новые объявления: " + announcements;
    }

    private static String text(int messages, boolean fromManager, boolean fromStore, String lastText,
                               int announcements, String lastTitle) {
        StringBuilder sb = new StringBuilder();
        if (messages > 0) {
            String who = fromManager && fromStore ? "От руководителя и кладовщика"
                    : fromManager ? "От руководителя" : fromStore ? "От кладовщика" : "Сообщение";
            sb.append(who).append(": ").append(lastText);
        }
        if (announcements > 0) {
            if (sb.length() > 0) sb.append("\n");
            sb.append("Объявление: ").append(lastTitle);
        }
        return sb.toString();
    }

    private static String get(String address) throws Exception {
        // Google Apps Script отвечает перенаправлением на googleusercontent.com — идём по нему
        for (int hop = 0; hop < 5; hop++) {
            HttpURLConnection connection = (HttpURLConnection) new URL(address).openConnection();
            connection.setConnectTimeout(20000);
            connection.setReadTimeout(30000);
            connection.setInstanceFollowRedirects(false);
            int code = connection.getResponseCode();
            if (code >= 300 && code < 400) {
                address = new URL(new URL(address), connection.getHeaderField("Location")).toString();
                connection.disconnect();
                continue;
            }
            if (code != 200) throw new Exception("HTTP " + code);
            try (InputStream in = connection.getInputStream()) {
                ByteArrayOutputStream out = new ByteArrayOutputStream();
                byte[] buffer = new byte[8192];
                int n;
                while ((n = in.read(buffer)) > 0) out.write(buffer, 0, n);
                return out.toString(StandardCharsets.UTF_8.name());
            } finally {
                connection.disconnect();
            }
        }
        throw new Exception("Слишком много перенаправлений");
    }
}
