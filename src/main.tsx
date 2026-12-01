import {StrictMode} from 'react';
import {createRoot} from 'react-dom/client';
import App from './App.tsx';
import './index.css';
import { startServerTimeSync } from './utils/serverTime';

startServerTimeSync();

createRoot(document.getElementById('root')!).render(
  <StrictMode>
    <App />
  </StrictMode>,
);

if (import.meta.env.DEV && 'serviceWorker' in navigator) {
  navigator.serviceWorker
    .getRegistrations()
    .then((registrations) => registrations.forEach((registration) => void registration.unregister()))
    .catch(() => undefined);
}

if (import.meta.env.PROD && 'serviceWorker' in navigator) {
  console.info('[LottoPro] build_loaded', {
    buildId: __APP_BUILD_ID__,
    timestamp: new Date().toISOString(),
  });

  navigator.serviceWorker
    .register('/sw.js')
    .then((registration) => {
      console.info('[LottoPro] sw_registered', {
        scope: registration.scope,
        hasWaiting: !!registration.waiting,
        buildId: __APP_BUILD_ID__,
      });

      registration.addEventListener('updatefound', () => {
        const installing = registration.installing;
        if (!installing) return;

        installing.addEventListener('statechange', () => {
          console.info('[LottoPro] sw_update_state', {
            state: installing.state,
            hasController: !!navigator.serviceWorker.controller,
            buildId: __APP_BUILD_ID__,
          });
        });
      });

      setInterval(() => {
        registration.update().catch((err) => {
          console.error('[LottoPro] sw_update_check_failed', err);
        });
      }, 60 * 1000);
    })
    .catch((error) => {
      if (error instanceof DOMException && error.name === 'InvalidStateError') {
        return;
      }
      console.error('Service worker registration failed:', error);
    });
}
