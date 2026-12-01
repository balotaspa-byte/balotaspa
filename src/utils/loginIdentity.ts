export const ADMIN_USERNAME = 'admin01';
const USER_EMAIL_DOMAIN = '@lottopro.system';

export function normalizeUsername(username: string): string {
  return username.trim().toLowerCase();
}

export function loginEmailForUsername(username: string, adminEmail: string | undefined): string {
  const normalized = normalizeUsername(username);
  if (!normalized || /[\s@]/.test(normalized)) {
    throw new Error('Ingresa un nombre de usuario válido, sin espacios ni correo.');
  }
  if (normalized === ADMIN_USERNAME) {
    const email = adminEmail?.trim().toLowerCase();
    if (!email) {
      throw new Error('Falta configurar el correo del administrador de BalotasPa.');
    }
    return email;
  }
  return `${normalized}${USER_EMAIL_DOMAIN}`;
}

export function rememberedUsername(value: string, adminEmail: string | undefined): string {
  const normalized = normalizeUsername(value);
  if (adminEmail && normalized === normalizeUsername(adminEmail)) return ADMIN_USERNAME;
  if (normalized.endsWith(USER_EMAIL_DOMAIN)) return normalized.slice(0, -USER_EMAIL_DOMAIN.length);
  return normalized;
}
