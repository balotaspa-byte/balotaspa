import { Capacitor } from '@capacitor/core';
import { PushNotifications } from '@capacitor/push-notifications';
import type { PluginListenerHandle } from '@capacitor/core';
import { doc, serverTimestamp, setDoc } from 'firebase/firestore';
import { db } from '../firebase';
import { useStore } from '../store/useStore';

export const RESULT_NOTIFICATIONS_CHANGED_EVENT = 'lottopro-result-notifications-changed';

const enabledPreferenceKey = (userId: string) => `lottopro-result-notifications-enabled:${userId}`;
const tokenDocumentKey = (userId: string) => `lottopro-result-notifications-token:${userId}`;

export function areResultNotificationsEnabled(userId: string): boolean {
  return localStorage.getItem(enabledPreferenceKey(userId)) !== 'false';
}

export async function setResultNotificationsEnabled(userId: string, enabled: boolean): Promise<void> {
  if (enabled) {
    const permissions = await PushNotifications.checkPermissions();
    const result = permissions.receive === 'granted'
      ? permissions
      : await PushNotifications.requestPermissions();
    if (result.receive !== 'granted') {
      throw new Error('El permiso de notificaciones fue denegado en el dispositivo.');
    }
  }

  const tokenDocumentId = localStorage.getItem(tokenDocumentKey(userId));
  if (tokenDocumentId) {
    await setDoc(doc(db, 'users', userId, 'pushTokens', tokenDocumentId), { enabled }, { merge: true });
  }

  localStorage.setItem(enabledPreferenceKey(userId), String(enabled));
  window.dispatchEvent(new CustomEvent(RESULT_NOTIFICATIONS_CHANGED_EVENT, {
    detail: { userId, enabled },
  }));
}

async function getTokenDocumentId(token: string): Promise<string> {
  const digest = await crypto.subtle.digest('SHA-256', new TextEncoder().encode(token));
  return Array.from(new Uint8Array(digest), (byte) => byte.toString(16).padStart(2, '0')).join('');
}

export async function registerForResultNotifications(userId: string): Promise<() => void> {
  if (!Capacitor.isNativePlatform() || !areResultNotificationsEnabled(userId)) return () => undefined;

  const listeners: PluginListenerHandle[] = [];
  let active = true;

  try {
    await PushNotifications.createChannel({
      id: 'results',
      name: 'Resultados',
      description: 'Avisos cuando se publican resultados de sorteos',
      importance: 5,
      visibility: 1,
    });

    listeners.push(await PushNotifications.addListener('registration', async ({ value }) => {
      const saveToken = (async () => {
        const tokenId = await getTokenDocumentId(value);
        if (!active) return;
        localStorage.setItem(tokenDocumentKey(userId), tokenId);
        const nextTokenDocument = doc(db, 'users', userId, 'pushTokens', tokenId);
        await setDoc(nextTokenDocument, {
          token: value,
          platform: Capacitor.getPlatform(),
          enabled: true,
          updatedAt: serverTimestamp(),
        });
      })();
      void saveToken.catch((error) => console.error('No se pudo guardar el token de notificaciones:', error));
    }));

    listeners.push(await PushNotifications.addListener('registrationError', (error) => {
      console.error('No se pudo registrar el dispositivo para notificaciones:', error);
    }));

    listeners.push(await PushNotifications.addListener('pushNotificationActionPerformed', () => {
      useStore.getState().setCurrentPage('results');
    }));

    const permissions = await PushNotifications.checkPermissions();
    const result = permissions.receive === 'granted'
      ? permissions
      : await PushNotifications.requestPermissions();
    if (result.receive !== 'granted') {
      throw new Error('El permiso de notificaciones fue denegado en el dispositivo.');
    }

    await PushNotifications.register();
  } catch (error) {
    active = false;
    await Promise.all(listeners.map((listener) => listener.remove()));
    throw error;
  }

  return () => {
    active = false;
    // Keep the token document so public result alerts continue after the daily sign-out.
    void Promise.all(listeners.map((listener) => listener.remove()))
      .catch((error) => console.error('No se pudo limpiar el registro de notificaciones:', error));
  };
}
