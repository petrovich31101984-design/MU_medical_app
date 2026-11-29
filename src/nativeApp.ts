// Связь с APK для Android (окно WebView, объект window.SMUmApp).
// APK раз в 15 минут сам проверяет новые сообщения и объявления, показывает уведомление
// и счётчик на иконке. Для этого сайт сообщает ему, какой сотрудник вошёл и что тот уже видел.
// В обычном браузере window.SMUmApp нет — функции ничего не делают.
import { useEffect } from 'react';
import { api } from './api';
import { useAuthStore } from './store/authStore';
import { useDataStore } from './store/dataStore';

interface NativeBridge {
  setSession(scriptUrl: string, employeeId: string): void;
  clearSession(): void;
  /** Что сотрудник уже видел в приложении: ID сообщений и объявлений (JSON-массивы) */
  markSeen(messageIdsJson: string, announcementIdsJson: string): void;
}

const bridge = (): NativeBridge | undefined => (window as unknown as { SMUmApp?: NativeBridge }).SMUmApp;

export const isNativeApp = () => !!bridge();

/** Подключается один раз в App: передаёт в APK вход/выход сотрудника и просмотренное */
export function useNativeAppSync() {
  const { isAuthenticated, employee } = useAuthStore();
  const { messages, announcements } = useDataStore();

  useEffect(() => {
    const native = bridge();
    if (!native) return;
    try {
      if (isAuthenticated && employee?.id) native.setSession(api.getConfigUrl(), String(employee.id));
      else native.clearSession();
    } catch { /* старая версия APK без этих функций */ }
  }, [isAuthenticated, employee?.id]);

  useEffect(() => {
    const native = bridge();
    if (!native || !isAuthenticated || !employee) return;
    // Пока приложение открыто, сотрудник видит счётчик непрочитанных на главном экране —
    // о том, что уже загружено, повторно уведомлять не нужно
    const messageIds = messages
      .filter(message => String(message.toId) === String(employee.id))
      .map(message => String(message.id));
    const announcementIds = announcements.map(announcement => String(announcement.id));
    if (messageIds.length === 0 && announcementIds.length === 0) return;
    try {
      native.markSeen(JSON.stringify(messageIds), JSON.stringify(announcementIds));
    } catch { /* старая версия APK */ }
  }, [messages, announcements, isAuthenticated, employee?.id]);
}
