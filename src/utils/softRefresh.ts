export const SOFT_REFRESH_EVENT = 'lottopro-soft-refresh';

// Vuelve a suscribir los datos en vivo sin recargar la página.
export const softRefresh = async (): Promise<void> => {
  window.dispatchEvent(new Event(SOFT_REFRESH_EVENT));
  await new Promise((resolve) => window.setTimeout(resolve, 600));
};
