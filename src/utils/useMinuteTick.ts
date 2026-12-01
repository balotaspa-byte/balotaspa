import { useEffect, useState } from 'react';
import { getServerNow } from './serverTime';

// Se actualiza al inicio de cada minuto (hora del servidor) y al volver a la app.
export function useMinuteTick(): number {
  const [tick, setTick] = useState(0);

  useEffect(() => {
    let timer: number;
    const schedule = () => {
      timer = window.setTimeout(() => {
        setTick((value) => value + 1);
        schedule();
      }, 60000 - (getServerNow() % 60000) + 50);
    };
    const refresh = () => {
      if (document.visibilityState !== 'visible') return;
      setTick((value) => value + 1);
      window.clearTimeout(timer);
      schedule();
    };
    schedule();
    document.addEventListener('visibilitychange', refresh);
    return () => {
      window.clearTimeout(timer);
      document.removeEventListener('visibilitychange', refresh);
    };
  }, []);

  return tick;
}
