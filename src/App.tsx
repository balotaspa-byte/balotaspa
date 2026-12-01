import React, { Suspense, lazy, useEffect, useRef, useState } from 'react';
import { SalesPanel } from './components/SalesPanel';
import { Sidebar } from './components/Sidebar';
import { GlobalHeader } from './components/GlobalHeader';
import { Ticket, BarChart3, History as HistoryIcon, Trophy, WifiOff, RotateCcw } from 'lucide-react';
import { cn } from './utils/helpers';
import { useStore } from './store/useStore';
import { AuthProvider } from './components/AuthProvider';
import { ErrorBoundary } from './components/ErrorBoundary';
import { syncServerTime } from './utils/serverTime';
import { softRefresh } from './utils/softRefresh';

// Si un m�dulo de p�gina no carga (red lenta o versi�n nueva publicada), se reintenta y luego se recarga una vez.
const lazyPage = <T extends React.ComponentType<any>>(factory: () => Promise<{ default: T }>) =>
  lazy(async () => {
    for (let attempt = 0; attempt < 3; attempt += 1) {
      try {
        const module = await factory();
        sessionStorage.removeItem('lottopro-chunk-reload');
        return module;
      } catch (error) {
        if (attempt === 2) {
          if (!sessionStorage.getItem('lottopro-chunk-reload')) {
            sessionStorage.setItem('lottopro-chunk-reload', '1');
            window.location.reload();
            return new Promise<never>(() => {});
          }
          throw error;
        }
        await new Promise((resolve) => window.setTimeout(resolve, 800 * (attempt + 1)));
      }
    }
    throw new Error('No se pudo cargar la p�gina.');
  });
const HistoryPage = lazyPage(() => import('./components/History/HistoryPage').then(({ HistoryPage }) => ({ default: HistoryPage })));
const StatsDashboard = lazyPage(() => import('./components/StatsDashboard').then(({ StatsDashboard }) => ({ default: StatsDashboard })));
const SettingsPage = lazyPage(() => import('./components/Settings/SettingsPage').then(({ SettingsPage }) => ({ default: SettingsPage })));
const ResultsPage = lazyPage(() => import('./components/ResultsPage').then(({ ResultsPage }) => ({ default: ResultsPage })));
const WinnersPage = lazyPage(() => import('./components/Winners/WinnersPage').then(({ WinnersPage }) => ({ default: WinnersPage })));
const SettlementPage = lazyPage(() => import('./components/SettlementPage').then(({ SettlementPage }) => ({ default: SettlementPage })));
const DashboardPage = lazyPage(() => import('./components/DashboardPage').then(({ DashboardPage }) => ({ default: DashboardPage })));
const ArchivePage = lazyPage(() => import('./components/ArchivePage').then(({ ArchivePage }) => ({ default: ArchivePage })));

const checkConnectivity = async () => {
  if (!navigator.onLine) return false;
  // Al volver a la app la red puede tardar en despertar; se reintenta antes de declarar "sin conexión".
  for (let attempt = 0; attempt < 3; attempt += 1) {
    if (await syncServerTime()) return true;
    if (!navigator.onLine) return false;
    await new Promise((resolve) => window.setTimeout(resolve, 2000));
  }
  return false;
};

const OfflineScreen: React.FC<{ onRetry: () => Promise<boolean> }> = ({ onRetry }) => {
  const [retrying, setRetrying] = useState(false);

  const handleRetry = async () => {
    setRetrying(true);
    try {
      await onRetry();
    } finally {
      setRetrying(false);
    }
  };

  return (
    <div className="fixed inset-0 z-[200] flex min-h-screen items-center justify-center bg-[#100b1e] px-4 text-white">
      <div className="w-full max-w-sm rounded-3xl border border-white/10 bg-white/5 p-6 text-center shadow-[0_20px_50px_rgba(0,0,0,0.35)] backdrop-blur-sm">
        <div className="mx-auto mb-4 flex h-16 w-16 items-center justify-center rounded-full border border-orange-400/40 bg-orange-500/10 text-orange-300">
          <WifiOff size={28} />
        </div>
        <h1 className="text-2xl font-black uppercase tracking-[0.2em] text-white">Sin conexión</h1>
        <p className="mt-3 text-sm leading-6 text-slate-300">
          Revisa tu conexión a internet y vuelve a intentarlo. La app queda bloqueada hasta que el servidor responda de nuevo.
        </p>
        <button
          type="button"
          onClick={handleRetry}
          disabled={retrying}
          className="mt-6 flex w-full items-center justify-center gap-2 rounded-2xl bg-white px-4 py-3 text-sm font-black uppercase tracking-[0.2em] text-violet-950 transition hover:opacity-95 disabled:cursor-not-allowed disabled:opacity-60"
        >
          <RotateCcw size={16} className={retrying ? 'animate-spin' : ''} />
          {retrying ? 'Reintentando...' : 'Reintentar'}
        </button>
      </div>
    </div>
  );
};

export default function App() {
  const { currentPage, setCurrentPage } = useStore();
  const [isSidebarOpen, setIsSidebarOpen] = useState(false);
  const [isOffline, setIsOffline] = useState(false);
  const isOfflineRef = useRef(false);
  const lastConnectionCheckAtRef = useRef(0);
  const connectionCheckRef = useRef<Promise<boolean> | null>(null);

  const refreshConnectionState = async (force = false): Promise<boolean> => {
    const now = performance.now();
    if (!force && now - lastConnectionCheckAtRef.current < 30_000) {
      return !isOfflineRef.current;
    }
    if (connectionCheckRef.current) return connectionCheckRef.current;

    lastConnectionCheckAtRef.current = now;
    const check = checkConnectivity().then((reachable) => {
      isOfflineRef.current = !reachable;
      setIsOffline(!reachable);
      return reachable;
    }).finally(() => {
      connectionCheckRef.current = null;
    });
    connectionCheckRef.current = check;
    return check;
  };

  const [pullProgress, setPullProgress] = useState(0);
  useEffect(() => {
    const TRIGGER = 170;
    let startY = 0;
    let active = false;
    let progress = 0;

    const canPull = (target: EventTarget | null) => {
      let el = target instanceof HTMLElement ? target : null;
      while (el && el !== document.body) {
        const style = window.getComputedStyle(el);
        if (style.position === 'fixed') return false;
        if (/(auto|scroll)/.test(style.overflowY) && el.scrollHeight > el.clientHeight && el.scrollTop > 0) return false;
        el = el.parentElement;
      }
      return true;
    };

    const onStart = (e: TouchEvent) => {
      active = e.touches.length === 1 && canPull(e.target);
      startY = e.touches[0].clientY;
      progress = 0;
    };
    const onMove = (e: TouchEvent) => {
      if (!active) return;
      const diff = e.touches[0].clientY - startY;
      if (diff <= 20) {
        if (progress) { progress = 0; setPullProgress(0); }
        return;
      }
      progress = Math.min((diff - 20) / TRIGGER, 1);
      setPullProgress(progress);
    };
    const onEnd = () => {
      if (active && progress >= 1) void softRefresh();
      active = false;
      progress = 0;
      setPullProgress(0);
    };

    document.addEventListener('touchstart', onStart, { passive: true });
    document.addEventListener('touchmove', onMove, { passive: true });
    document.addEventListener('touchend', onEnd);
    document.addEventListener('touchcancel', onEnd);
    return () => {
      document.removeEventListener('touchstart', onStart);
      document.removeEventListener('touchmove', onMove);
      document.removeEventListener('touchend', onEnd);
      document.removeEventListener('touchcancel', onEnd);
    };
  }, []);

  useEffect(() => {
    if (!isOffline) return;
    const timer = window.setInterval(() => void refreshConnectionState(true), 8000);
    return () => window.clearInterval(timer);
  }, [isOffline]);

  useEffect(() => {
    void refreshConnectionState(true);

    const handleOnline = () => {
      void refreshConnectionState(true);
    };

    const handleOffline = () => {
      void refreshConnectionState(true);
    };

    const handleVisibilityChange = () => {
      if (document.visibilityState === 'visible') void refreshConnectionState();
    };

    window.addEventListener('online', handleOnline);
    window.addEventListener('offline', handleOffline);
    document.addEventListener('visibilitychange', handleVisibilityChange);

    return () => {
      window.removeEventListener('online', handleOnline);
      window.removeEventListener('offline', handleOffline);
      document.removeEventListener('visibilitychange', handleVisibilityChange);
    };
  }, []);

  return (
    <ErrorBoundary>
      <AuthProvider>
        <div className="flex flex-col h-[100dvh] max-w-[400px] mx-auto bg-gradient-to-b from-[#24123a] via-[#170d2c] to-[#100b1e] border border-white/5 shadow-[0_18px_50px_rgba(2,6,23,0.65)] overflow-hidden relative">
          {pullProgress > 0 && (
            <div
              className="pointer-events-none absolute left-1/2 top-2 z-[150] -translate-x-1/2 rounded-full bg-brand-primary p-2 text-black shadow-lg"
              style={{ opacity: pullProgress, transform: `translate(-50%, ${pullProgress * 40}px)` }}
            >
              <RotateCcw size={18} style={{ transform: `rotate(${pullProgress * 360}deg)` }} />
            </div>
          )}
          <Sidebar isOpen={isSidebarOpen} onClose={() => setIsSidebarOpen(false)} />
          <GlobalHeader onMenuClick={() => setIsSidebarOpen(true)} />
          <main className="flex-1 overflow-hidden relative">
            <Suspense fallback={<div className="flex h-full items-center justify-center bg-[#170d2c]"><div className="h-8 w-8 animate-spin rounded-full border-2 border-brand-primary border-t-transparent" /></div>}>
              {currentPage === 'sales' && <SalesPanel />}
              {currentPage === 'history' && <HistoryPage />}
              {currentPage === 'stats' && <StatsDashboard />}
              {currentPage === 'results' && <ResultsPage />}
              {currentPage === 'settings' && <SettingsPage />}
              {currentPage === 'winners' && <WinnersPage />}
              {currentPage === 'settlement' && <SettlementPage />}
              {currentPage === 'dashboard' && <DashboardPage />}
              {currentPage === 'archives' && <ArchivePage />}
            </Suspense>
          </main>
          <nav className="bg-[#170d2c] border-t border-white/5 flex-none flex justify-around items-center py-1 h-[52px] safe-area-bottom z-50">
            <button
              onClick={() => setCurrentPage('sales')}
              className={cn(
                'flex flex-col items-center gap-1 transition-all',
                currentPage === 'sales' ? 'text-brand-primary scale-105' : 'text-slate-500'
              )}
            >
              <Ticket size={20} strokeWidth={currentPage === 'sales' ? 2.5 : 2} />
              <span className="text-[7px] font-black uppercase tracking-widest text-white">Ventas</span>
            </button>

            <button
              onClick={() => setCurrentPage('history')}
              className={cn(
                'flex flex-col items-center gap-1 transition-all',
                currentPage === 'history' ? 'text-brand-primary scale-105' : 'text-slate-500'
              )}
            >
              <HistoryIcon size={20} strokeWidth={currentPage === 'history' ? 2.5 : 2} />
              <span className="text-[7px] font-black uppercase tracking-widest text-white">Historial</span>
            </button>

            <button
              onClick={() => setCurrentPage('results')}
              className={cn(
                'flex flex-col items-center gap-1 transition-all',
                currentPage === 'results' ? 'text-brand-primary scale-105' : 'text-slate-500'
              )}
            >
              <Trophy size={20} strokeWidth={currentPage === 'results' ? 2.5 : 2} />
              <span className="text-[7px] font-black uppercase tracking-widest text-white">Resultados</span>
            </button>

            <button
              onClick={() => setCurrentPage('stats')}
              className={cn(
                'flex flex-col items-center gap-1 transition-all',
                currentPage === 'stats' ? 'text-brand-primary scale-105' : 'text-slate-500'
              )}
            >
              <BarChart3 size={20} strokeWidth={currentPage === 'stats' ? 2.5 : 2} />
              <span className="text-[7px] font-black uppercase tracking-widest text-white">Reportes</span>
            </button>
          </nav>
        </div>
        {isOffline && <OfflineScreen onRetry={() => refreshConnectionState(true)} />}
      </AuthProvider>
    </ErrorBoundary>
  );
}
