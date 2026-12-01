import React, { useEffect, useRef, useState } from 'react';
import { auth, db } from '../firebase';
import { 
  onAuthStateChanged, 
  signInWithEmailAndPassword, 
  signOut
} from 'firebase/auth';
import { doc, getDoc, onSnapshot, collection, query, where, orderBy, Timestamp, enableNetwork } from 'firebase/firestore';
import { SOFT_REFRESH_EVENT } from '../utils/softRefresh';
import { useStore, Draw, Ticket, User } from '../store/useStore';
import {
  areResultNotificationsEnabled,
  registerForResultNotifications,
  RESULT_NOTIFICATIONS_CHANGED_EVENT,
} from '../services/resultPushNotifications';
import { Eye, EyeOff } from 'lucide-react';
import { getBusinessDate, getBusinessDayStart, normalizeUserRole } from '../utils/helpers';
import { loginEmailForUsername, normalizeUsername, rememberedUsername } from '../utils/loginIdentity';
import { isExcessOnlyDrawChange } from '../utils/drawUtils';
import { motion } from 'motion/react';

export const AuthProvider: React.FC<{ children: React.ReactNode }> = ({ children }) => {
  const [loading, setLoading] = useState(true);
  const [refreshTick, setRefreshTick] = useState(0);
  const [authError, setAuthError] = useState<string | null>(null);
  const [username, setUsername] = useState('');
  const [password, setPassword] = useState('');
  const [rememberMe, setRememberMe] = useState(false);
  const [showPassword, setShowPassword] = useState(false);
  const [dailyWelcomeName, setDailyWelcomeName] = useState<string | null>(null);
  const [resultNotificationsEnabled, setResultNotificationsEnabled] = useState(true);
  const manualLoginRef = useRef(false);
  const forcedLogoutMessageRef = useRef<string | null>(null);
  const { setCurrentUser } = useStore();
  const currentStoreUser = useStore((state) => state.currentUser);

  useEffect(() => {
    if (!dailyWelcomeName) return;
    const timeout = window.setTimeout(() => setDailyWelcomeName(null), 5000);
    return () => window.clearTimeout(timeout);
  }, [dailyWelcomeName]);

  useEffect(() => {
    const savedUsername = localStorage.getItem('lottopro_remembered_email');
    if (savedUsername) {
      setUsername(rememberedUsername(savedUsername, import.meta.env.VITE_ADMIN_LOGIN_EMAIL));
      setRememberMe(true);
    }
  }, []);

  useEffect(() => {
    const unsubscribe = onAuthStateChanged(auth, async (firebaseUser) => {
      setAuthError(null);
      if (firebaseUser) {
        const cachedUser = useStore.getState().currentUser;
        const canRestoreCachedSession = cachedUser?.id === firebaseUser.uid &&
          cachedUser.status === 'active' && normalizeUserRole(cachedUser.role) !== null;
        if (canRestoreCachedSession) {
          setCurrentUser(cachedUser);
          setLoading(false);
        } else {
          setLoading(true);
        }
        
        try {
          let userData: User | null = canRestoreCachedSession ? cachedUser : null;

          if (!userData) {
            const userRef = doc(db, 'users', firebaseUser.uid);
            const userSnap = await getDoc(userRef);

            if (userSnap.exists()) {
              const profile = userSnap.data();
              const role = normalizeUserRole(profile.role);
              if (!role) {
                forcedLogoutMessageRef.current = 'El rol de esta cuenta ya no está disponible. Contacta al administrador.';
                throw new Error('Unsupported user role.');
              }
              userData = {
                ...profile,
                id: userSnap.id,
                role,
              } as User;
            } else {
              forcedLogoutMessageRef.current = 'La cuenta no tiene un perfil configurado. Contacta al administrador.';
              throw new Error('User profile not found in database.');
            }
          }

          if (userData.status === 'inactive') {
            manualLoginRef.current = false;
            forcedLogoutMessageRef.current = 'Tu cuenta fue desactivada. Contacta al administrador.';
            void signOut(auth).catch((error) => console.error('Error signing out inactive user:', error));
            setCurrentUser(null);
          } else {
            setCurrentUser(userData);
            if (manualLoginRef.current) {
              manualLoginRef.current = false;
              const welcomeKey = `lottopro-welcome-v3-${firebaseUser.uid}`;
              const businessDate = getBusinessDate();
              if (localStorage.getItem(welcomeKey) !== businessDate) {
                localStorage.setItem(welcomeKey, businessDate);
                setDailyWelcomeName(userData.name);
              }
            }
          }

        } catch (error) {
          manualLoginRef.current = false;
          console.error('Auth state change error:', error);
          setAuthError('No se pudo validar tu cuenta. Comprueba tu conexión o contacta al administrador.');
          if (auth.currentUser) {
            void signOut(auth).catch((signOutError) => console.error('Error clearing stalled session:', signOutError));
          }
          setCurrentUser(null);
        }

        setLoading(false);
      } else {
        setCurrentUser(null);
        setAuthError(forcedLogoutMessageRef.current);
        forcedLogoutMessageRef.current = null;
        manualLoginRef.current = false;
        setLoading(false);
      }
    }, (error) => {
      console.error('Auth state observer error:', error);
      setAuthError('No se pudo conectar con el servicio de acceso. Comprueba tu conexión.');
      setCurrentUser(null);
      setLoading(false);
    });

    return () => {
      unsubscribe();
    };
  }, [setCurrentUser]);


  useEffect(() => {
    const handler = () => {
      void enableNetwork(db).catch(() => undefined);
      setRefreshTick((tick) => tick + 1);
    };
    window.addEventListener(SOFT_REFRESH_EVENT, handler);
    return () => window.removeEventListener(SOFT_REFRESH_EVENT, handler);
  }, []);

  useEffect(() => {
    if (!currentStoreUser) {
      setResultNotificationsEnabled(true);
      return;
    }

    setResultNotificationsEnabled(areResultNotificationsEnabled(currentStoreUser.id));
    const handlePreferenceChange = (event: Event) => {
      const { userId, enabled } = (event as CustomEvent<{ userId: string; enabled: boolean }>).detail;
      if (userId === currentStoreUser.id) setResultNotificationsEnabled(enabled);
    };
    window.addEventListener(RESULT_NOTIFICATIONS_CHANGED_EVENT, handlePreferenceChange);
    return () => window.removeEventListener(RESULT_NOTIFICATIONS_CHANGED_EVENT, handlePreferenceChange);
  }, [currentStoreUser?.id]);

  useEffect(() => {
    if (!currentStoreUser || !resultNotificationsEnabled) return;
    let cancelled = false;
    let removeListeners: () => void = () => {};

    void registerForResultNotifications(currentStoreUser.id)
      .then((cleanup) => {
        if (cancelled) cleanup();
        else removeListeners = cleanup;
      })
      .catch((error) => {
        console.error('No se pudieron activar las notificaciones de resultados:', error);
      });

    return () => {
      cancelled = true;
      removeListeners();
    };
  }, [currentStoreUser?.id, resultNotificationsEnabled]);

  useEffect(() => {
    if (!currentStoreUser) {
      useStore.setState({ tickets: [], users: [], ticketsOwnerId: null, isTicketsRefreshing: false });
      return;
    }

    useStore.setState((state) => ({
      tickets: state.ticketsOwnerId === currentStoreUser.id
        ? state.tickets.filter((ticket) => typeof ticket.timestamp === 'number' && getBusinessDate(ticket.timestamp) === getBusinessDate())
        : [],
      ticketsOwnerId: currentStoreUser.id,
      isTicketsRefreshing: true,
      users: currentStoreUser.role === 'CEO' ? state.users : [],
    }));

    let receivedDrawsSnapshot = false;
    const drawsSub = onSnapshot(collection(db, 'draws'), (snapshot) => {
      const remoteDraws = snapshot.docs.map((drawDoc) => ({
        ...drawDoc.data(),
        id: drawDoc.id,
      } as Draw));
      const previousDraws = useStore.getState().draws;
      const shouldRecalculatePrizes = !receivedDrawsSnapshot || snapshot.docChanges().some((change) => {
        if (change.type !== 'modified') return true;
        const previous = previousDraws.find((draw) => draw.id === change.doc.id);
        const next = { ...change.doc.data(), id: change.doc.id } as Draw;
        return !isExcessOnlyDrawChange(previous, next);
      });
      receivedDrawsSnapshot = true;

      useStore.setState((state) => {
        const mergedDraws = new Map<string, Draw>();
        remoteDraws.forEach((draw) => {
          const existingDraw = state.draws.find((d) => d.id === draw.id);
          const mergedDraw = { ...existingDraw, ...draw };
          if (!Object.prototype.hasOwnProperty.call(draw, 'results')) {
            delete mergedDraw.results;
            delete mergedDraw.resultsEnteredAt;
          }
          mergedDraws.set(draw.id, mergedDraw);
        });

        const activeIds = new Set(remoteDraws.map((draw) => draw.id));
        const preservedDraws = state.draws.filter((draw) => !activeIds.has(draw.id) && draw.results !== undefined);
        return { draws: [...Array.from(mergedDraws.values()), ...preservedDraws] };
      });
      if (shouldRecalculatePrizes) useStore.getState().recalculatePrizes();
    }, (err) => console.error('Draws subscription error:', err));

    const businessDayStart = getBusinessDayStart();
    const ticketsQuery = currentStoreUser.role === 'CEO'
      ? query(collection(db, 'tickets'), where('timestamp', '>=', businessDayStart), orderBy('timestamp', 'desc'))
      : query(
            collection(db, 'tickets'),
            where('userId', '==', currentStoreUser.id),
            where('timestamp', '>=', businessDayStart),
            orderBy('timestamp', 'desc'),
          );
    const ticketsSub = onSnapshot(ticketsQuery, (snapshot) => {
      const tickets = snapshot.docs
        .map((ticketDoc) => ({ ...ticketDoc.data(), id: ticketDoc.id } as Ticket))
        .filter((ticket) => typeof ticket.timestamp === 'number' && getBusinessDate(ticket.timestamp) === getBusinessDate())
        .sort((a, b) => b.timestamp - a.timestamp);
      useStore.setState({
        tickets,
        ticketsOwnerId: currentStoreUser.id,
        lastTicketsSyncAt: Date.now(),
        isTicketsRefreshing: false,
      });
      // Los premios no se guardan en Firestore; se recalculan con los resultados vigentes.
      useStore.getState().recalculatePrizes();
    }, (err) => {
      useStore.setState({ isTicketsRefreshing: false });
      console.error('Tickets subscription error:', err);
    });

    const settingsSubscriptions = [
      onSnapshot(doc(db, 'gameSettings', 'general'), (snapshot) => {
        if (!snapshot.exists()) return;
        const generalSettings = snapshot.data();
        const resetValue = generalSettings.sessionResetAt;
        const resetAt = resetValue instanceof Timestamp
          ? resetValue.toMillis()
          : typeof resetValue === 'number'
            ? resetValue
            : 0;
        const lastSignInAt = Date.parse(auth.currentUser?.metadata.lastSignInTime || '');

        if (resetAt > 0 && Number.isFinite(lastSignInAt) && resetAt > lastSignInAt) {
          forcedLogoutMessageRef.current = 'Tu sesión se cerró al iniciar el nuevo día. Inicia sesión nuevamente.';
          useStore.setState({
            currentUser: null,
            tickets: [],
            users: [],
            ticketsOwnerId: null,
            isTicketsRefreshing: false,
            lastSelectedDrawId: null,
          });
          void signOut(auth).catch((error) => console.error('Error signing out after daily archive:', error));
          return;
        }

        const settingsToApply = Object.fromEntries(
          Object.entries(generalSettings).filter(([key]) => key !== 'sessionResetAt')
        );
        useStore.setState((state) => ({ settings: { ...state.settings, ...settingsToApply } }));
      }, (err) => console.error('General settings subscription error:', err)),
      onSnapshot(doc(db, 'gameSettings', 'pale'), (snapshot) => {
        if (!snapshot.exists()) return;
        useStore.setState((state) => ({
          settings: { ...state.settings, pale: { ...state.settings.pale, ...snapshot.data() } },
        }));
      }, (err) => console.error('Pale settings subscription error:', err)),
      onSnapshot(doc(db, 'gameSettings', 'billete'), (snapshot) => {
        if (!snapshot.exists()) return;
        useStore.setState((state) => ({
          settings: { ...state.settings, billete: { ...state.settings.billete, ...snapshot.data() } },
        }));
      }, (err) => console.error('Billete settings subscription error:', err)),
    ];

    let usersSub: (() => void) | undefined;
    const ownProfileSub = onSnapshot(doc(db, 'users', currentStoreUser.id), (snapshot) => {
      if (snapshot.metadata.fromCache && !snapshot.exists()) return;
      const profileData = snapshot.exists() ? snapshot.data() : null;
      const role = profileData ? normalizeUserRole(profileData.role) : null;
      const profile = profileData && role
        ? ({ ...profileData, id: snapshot.id, role } as User)
        : null;
      if (!profile || profile.status === 'inactive') {
        forcedLogoutMessageRef.current = profileData && !role
          ? 'El rol de esta cuenta ya no está disponible. Contacta al administrador.'
          : 'Tu cuenta fue desactivada. Contacta al administrador.';
        useStore.setState({ currentUser: null });
        void signOut(auth).catch((error) => console.error('Error signing out revoked user:', error));
        return;
      }
      useStore.setState({ currentUser: profile });
    }, (err) => console.error('Profile subscription error:', err));
    if (currentStoreUser.role === 'CEO') {
      usersSub = onSnapshot(collection(db, 'users'), (snapshot) => {
        const users = snapshot.docs.flatMap((userDoc) => {
          const profile = userDoc.data();
          const role = normalizeUserRole(profile.role);
          if (!role) {
            console.warn('Usuario omitido por rol no compatible:', userDoc.id);
            return [];
          }
          return [{
            ...profile,
            id: userDoc.id,
            role,
          } as User];
        });
        useStore.setState({ users });
      }, (err) => console.error('Users subscription error:', err));
    }

    return () => {
      drawsSub();
      ticketsSub();
      settingsSubscriptions.forEach((unsubscribe) => unsubscribe());
      usersSub?.();
      ownProfileSub();
    };
  }, [currentStoreUser?.id, currentStoreUser?.role, refreshTick]);


  const handleLogin = async (e: React.FormEvent) => {
    e.preventDefault();
    setAuthError(null);
    setShowPassword(false);

    if (!username.trim() || !password.trim()) {
        setAuthError("Usuario y contraseña son requeridos.");
        return;
    }
    let loginEmail: string;
    try {
      loginEmail = loginEmailForUsername(username, import.meta.env.VITE_ADMIN_LOGIN_EMAIL);
    } catch (error) {
      setAuthError(error instanceof Error ? error.message : 'No se pudo validar el usuario.');
      return;
    }
    setLoading(true);
    manualLoginRef.current = true;
    try {
      if (rememberMe) {
        localStorage.setItem('lottopro_remembered_email', normalizeUsername(username));
      } else {
        localStorage.removeItem('lottopro_remembered_email');
      }
      await signInWithEmailAndPassword(auth, loginEmail, password);
    } catch (error: any) {
      manualLoginRef.current = false;
      const invalidCredentials = ['auth/invalid-credential', 'auth/user-not-found', 'auth/wrong-password', 'auth/invalid-email']
        .includes(error?.code);
      setAuthError(invalidCredentials
        ? 'Usuario o contraseña incorrecta'
        : error?.code === 'auth/network-request-failed'
          ? 'No se pudo conectar con el servicio de acceso. Comprueba internet e intenta de nuevo.'
          : 'No se pudo conectar con el servicio de acceso. Intenta de nuevo.');
      setLoading(false);
    }
  };

  if (loading) {
    return (
      <div className="flex h-screen flex-col items-center justify-center gap-3 bg-[#170d2c] text-white">
        <img src="/icons/balotaspa.svg" alt="" className="h-16 w-16 rounded-2xl" />
        <p className="text-xs font-bold uppercase tracking-widest text-white">Cargando BalotasPa</p>
      </div>
    );
  }

  if (!currentStoreUser) {
    return (
      <div className="flex h-[100dvh] flex-col items-center overflow-y-auto bg-[radial-gradient(ellipse_at_top,_#4c1d75_0%,_#1c1034_48%,_#100b1e_100%)] p-5 text-white">
        <div className="my-auto w-full max-w-md rounded-[2rem] border border-violet-300/15 bg-[#1e1434]/95 p-6 shadow-2xl shadow-black/40 sm:p-8">
          <div className="mb-8 text-center">
            <img src="/icons/balotaspa.svg" alt="" className="mx-auto h-20 w-20 rounded-[1.4rem] shadow-lg shadow-purple-950/50" />
            <h1 className="mt-4 text-3xl font-black tracking-tight">BalotasPa</h1>
            <p className="mt-2 text-sm text-white">Bienvenido, inicia sesión para continuar</p>
          </div>

          {authError && (
            <div className="mb-6 p-4 bg-red-500/10 border border-red-500/20 rounded-2xl text-red-500">
              <p className="text-xs font-bold text-center uppercase tracking-tight">{authError}</p>
            </div>
          )}

          <form onSubmit={handleLogin} className="space-y-4">
             <div>
              <label htmlFor="login-username" className="mb-2 block text-xs font-bold uppercase tracking-wide text-white">Usuario</label>
              <input 
                  id="login-username"
                  type="text"
                  autoComplete="username"
                  autoCapitalize="none"
                  value={username}
                  onChange={(e) => setUsername(e.target.value)}
                  placeholder="Escribe tu usuario"
                  className="w-full rounded-xl border border-violet-200/15 bg-white/5 px-4 py-3 text-sm text-white outline-none placeholder:text-violet-200/40 focus:border-violet-400 focus:ring-2 focus:ring-violet-400/20"
                  required
                />
            </div>
            <div>
              <label htmlFor="login-password" className="mb-2 block text-xs font-bold uppercase tracking-wide text-white">Contraseña</label>
              <div className="relative">
                <input 
                    id="login-password"
                    type={showPassword ? 'text' : 'password'}
                    autoComplete="current-password"
                    value={password}
                    onChange={(e) => setPassword(e.target.value)}
                    placeholder="••••••••"
                    className="w-full rounded-xl border border-violet-200/15 bg-white/5 px-4 py-3 pr-12 text-sm text-white outline-none placeholder:text-violet-200/40 focus:border-violet-400 focus:ring-2 focus:ring-violet-400/20"
                    required
                  />
                <button type="button" onClick={() => setShowPassword(!showPassword)} aria-label={showPassword ? 'Ocultar contraseña' : 'Mostrar contraseña'} className="absolute inset-y-0 right-0 flex items-center px-4 text-violet-200/70 hover:text-white">
                  {showPassword ? <EyeOff size={20}/> : <Eye size={20}/>}
                </button>
              </div>
            </div>

            <div className="flex items-center justify-between text-xs mt-2">
                <label className="flex cursor-pointer items-center gap-2 text-white">
                    <input type="checkbox" checked={rememberMe} onChange={(e) => setRememberMe(e.target.checked)} className="h-4 w-4 accent-violet-500"/>
                    Recordar usuario
                </label>
            </div>

            <button 
              type="submit"
              className="mt-4 h-12 w-full rounded-xl bg-white text-sm font-bold uppercase tracking-widest text-violet-950 shadow-lg shadow-violet-950/40 transition-all hover:bg-violet-50 active:scale-95"
            >
              Iniciar Sesión
            </button>
          </form>

        </div>
      </div>
    );
  }

  return (
    <>
      {children}
      {dailyWelcomeName && (
        <motion.div
          initial={{ opacity: 0 }}
          animate={{ opacity: 1 }}
          exit={{ opacity: 0 }}
          className="fixed inset-0 z-[200] flex items-center justify-center bg-[#100b1e] text-white"
        >
          <div className="flex flex-col items-center gap-4">
            <div className="relative flex h-36 w-36 items-center justify-center">
              <div className="absolute inset-10 rounded-full bg-brand-primary/20 blur-2xl" />
              {[0, 1, 2, 3, 4].map((ring) => (
                <motion.span
                  key={ring}
                  initial={{ scale: 0.08, rotate: -360, opacity: 0 }}
                  animate={{ scale: 3.2, rotate: ring % 2 === 0 ? 1080 : -1080, opacity: [0, 1, 0] }}
                  transition={{ duration: 1.9, delay: ring * 0.16, ease: 'easeOut' }}
                  className="absolute inset-8 rounded-full border-[3px] border-transparent border-r-brand-primary/70 border-t-brand-primary"
                />
              ))}
              <motion.div
                initial={{ scale: 0.04, rotate: -1080, opacity: 0 }}
                animate={{ scale: [0.04, 1.22, 1], rotate: [-1080, 20, 0], opacity: 1 }}
                transition={{ duration: 2, times: [0, 0.7, 1], ease: 'easeOut' }}
                className="relative flex h-20 w-20 items-center justify-center rounded-2xl border border-brand-primary/30 bg-brand-primary/10 text-brand-primary shadow-lg shadow-brand-primary/10"
              >
                <img src="/icons/balotaspa.svg" alt="" className="h-full w-full rounded-2xl" />
              </motion.div>
            </div>
            <div className="text-center">
              <p className="text-xl font-black">BalotasPa</p>
              <p className="mt-1 text-sm font-semibold text-slate-300">Bienvenido, {dailyWelcomeName}</p>
            </div>
          </div>
        </motion.div>
      )}
    </>
  );
};
