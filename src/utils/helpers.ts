import { clsx, type ClassValue } from 'clsx';
import { twMerge } from 'tailwind-merge';
import { getServerNow } from './serverTime';
import { getBusinessDateForTimestamp } from './businessDate';

export function cn(...inputs: ClassValue[]) {
  return twMerge(clsx(inputs));
}

export function formatAMPM(time: string) {
  if (!time) return '';
  const [hours, minutes] = time.split(':');
  let h = parseInt(hours, 10);
  const ampm = h >= 12 ? 'PM' : 'AM';
  h = h % 12;
  h = h ? h : 12; // the hour '0' should be '12'
  return `${h}:${minutes} ${ampm}`;
}

export function timeToMinutes(time: string): number {
  if (!time) return 0;
  const [hours, minutes] = time.split(':').map(Number);
  return hours * 60 + minutes;
}

export function minutesToTime(minutes: number): string {
  const h = Math.floor(minutes / 60);
  const m = minutes % 60;
  return `${h.toString().padStart(2, '0')}:${m.toString().padStart(2, '0')}`;
}

export function generateId() {
  return Math.random().toString(36).substring(2, 9);
}

export function generateSellerId() {
  const chars = 'ABCDEFGHIJKLMNOPQRSTUVWXYZ0123456789';
  let result = '';
  for (let i = 0; i < 6; i++) {
    result += chars.charAt(Math.floor(Math.random() * chars.length));
  }
  return result;
}

export function normalizeUserRole(role: unknown): 'CEO' | 'VENDEDOR' | 'USUARIO' | null {
  if (typeof role !== 'string') return null;
  switch (role.trim().toLowerCase()) {
    case 'ceo':
      return 'CEO';
    case 'vendedor':
    case 'seller':
      return 'VENDEDOR';
    case 'usuario':
    case 'líder':
    case 'lider':
    case 'leader':
      return 'USUARIO';
    default:
      return null;
  }
}

export function getUserRoleLabel(role: unknown): string {
  const normalizedRole = normalizeUserRole(role);
  if (normalizedRole === 'CEO') return 'Administrador';
  if (normalizedRole === 'VENDEDOR') return 'Vendedor';
  if (normalizedRole === 'USUARIO') return 'Líder';
  return typeof role === 'string' && role.trim() ? role : 'Rol no reconocido';
}

export function normalizePale(number: string) {
  const digitsOnly = (number || '').replace(/\D/g, '');
  if (digitsOnly.length !== 4) return number;
  const n1 = digitsOnly.substring(0, 2);
  const n2 = digitsOnly.substring(2, 4);
  return [n1, n2].sort().join('-');
}

export function getPaleParts(number: string): [string, string] | null {
  const digitsOnly = (number || '').replace(/\D/g, '');
  if (digitsOnly.length !== 4) return null;
  const n1 = digitsOnly.substring(0, 2);
  const n2 = digitsOnly.substring(2, 4);
  const sorted = [n1, n2].sort();
  return [sorted[0], sorted[1]];
}

export function formatPaleAsEntered(number: string): string {
  const digitsOnly = (number || '').replace(/\D/g, '');
  if (digitsOnly.length !== 4) return number;
  return `${digitsOnly.substring(0, 2)}-${digitsOnly.substring(2, 4)}`;
}

export function formatPlayNumberForDisplay(number: string, type?: string): string {
  if (!number) return '';
  const normalizedType = (type || '').toUpperCase();
  const isPaleType = normalizedType === 'PALÉ' || normalizedType === 'PALÃ‰' || normalizedType === 'PALE';
  if (!isPaleType) return number;
  return formatPaleAsEntered(number);
}

export function getPlayTypeAbbreviation(type: string): string {
  switch (type.toUpperCase()) {
    case 'PALÉ':
    case 'PALE':
    case 'PALÃ‰':
      return 'PL';
    case 'BILLETE_ESPECIAL':
      return 'BE';
    case 'BILLETE':
      return 'BL';
    default:
      return 'CH';
  }
}

export function getCustomerDisplayName(
  customerName?: string,
  sequenceNumber?: number,
  fallbackSeed?: string,
): string {
  const cleanName = (customerName || '').trim();
  if (cleanName) return cleanName.toUpperCase();

  if (typeof sequenceNumber === 'number' && Number.isFinite(sequenceNumber)) {
    return `CLIENTE GENERAL ${sequenceNumber.toString().padStart(4, '0')}`;
  }

  const fallback = (fallbackSeed || '').replace(/\W/g, '').slice(-4).toUpperCase();
  return fallback ? `CLIENTE GENERAL ${fallback}` : 'CLIENTE GENERAL';
}

export function getCurrentTimeMinutes(): number {
  const parts = new Intl.DateTimeFormat('en-US', {
    timeZone: 'America/Panama',
    hour: '2-digit',
    minute: '2-digit',
    hourCycle: 'h23',
  }).formatToParts(new Date(getServerNow()));
  const values = Object.fromEntries(parts.map((part) => [part.type, Number(part.value)]));
  return values.hour * 60 + values.minute;
}

export function getBusinessDate(timestamp = getServerNow()): string {
  return getBusinessDateForTimestamp(timestamp);
}

export function getBusinessDayStart(timestamp = getServerNow()): number {
  const [year, month, day] = getBusinessDate(timestamp).split('-').map(Number);
  return Date.UTC(year, month - 1, day, 7);
}

export function sortDrawsByTime<T extends { drawTimeSort?: number; drawTime?: string }>(draws: T[]): T[] {
  const now = getCurrentTimeMinutes();

  return [...draws].sort((a, b) => {
    const getMinutes = (draw: T) => {
      if (typeof draw.drawTimeSort === 'number') return draw.drawTimeSort;
      if (!draw.drawTime) return Number.POSITIVE_INFINITY;
      const [hours, minutes] = draw.drawTime.split(':').map(Number);
      return Number.isFinite(hours) && Number.isFinite(minutes) ? hours * 60 + minutes : Number.POSITIVE_INFINITY;
    };
    const aMinutes = getMinutes(a);
    const bMinutes = getMinutes(b);

    if (!Number.isFinite(aMinutes)) return Number.isFinite(bMinutes) ? 1 : 0;
    if (!Number.isFinite(bMinutes)) return -1;

    const getDistanceFromNow = (minutes: number) => {
      const delta = minutes - now;
      return delta < 0 ? delta + 24 * 60 : delta;
    };

    return getDistanceFromNow(aMinutes) - getDistanceFromNow(bMinutes) || aMinutes - bMinutes;
  });
}

export function sortDrawsChronologically<T extends { drawTimeSort?: number; drawTime?: string }>(draws: T[]): T[] {
  const getMinutes = (draw: T) => {
    if (typeof draw.drawTimeSort === 'number') return draw.drawTimeSort;
    if (!draw.drawTime) return Number.POSITIVE_INFINITY;
    const [hours, minutes] = draw.drawTime.split(':').map(Number);
    return Number.isFinite(hours) && Number.isFinite(minutes) ? hours * 60 + minutes : Number.POSITIVE_INFINITY;
  };

  return [...draws].sort((a, b) => getMinutes(a) - getMinutes(b));
}

export function sortDrawsByScheduleDescending<T extends { drawTimeSort?: number; drawTime?: string }>(draws: T[]): T[] {
  return sortDrawsChronologically(draws).reverse();
}

export function toCents(amount: number): number {
  return Math.round(amount * 100);
}

export function fromCents(cents: number): number {
  return cents / 100;
}

export function formatCurrency(amount: number): string {
  return amount.toLocaleString('en-US', {
    minimumFractionDigits: 2,
    maximumFractionDigits: 2,
  });
}

export function getDrawStatus(draw: { closeTimeSort?: number; results?: string[] }): 'open' | 'closed' {
  if (draw.results && draw.results.length > 0) return 'closed';
  return hasDrawClosedByTime(draw) ? 'closed' : 'open';
}

// El día de negocio empieza a las 2:00 (hora de Panamá), igual que getBusinessDate.
const BUSINESS_DAY_START_MINUTES = 120;
const toBusinessMinutes = (minutes: number) => (minutes - BUSINESS_DAY_START_MINUTES + 1440) % 1440;

export function hasDrawClosedByTime(draw: { closeTimeSort?: number }): boolean {
  if (draw.closeTimeSort === undefined) return false;
  return toBusinessMinutes(getCurrentTimeMinutes()) >= toBusinessMinutes(draw.closeTimeSort);
}

interface DrawOrderFields {
  id: string;
  results?: string[];
  resultsEnteredAt?: number;
  closeTimeSort?: number;
  drawTimeSort?: number;
}

const minutesUntilClose = (draw: DrawOrderFields): number =>
  draw.closeTimeSort === undefined ? Number.POSITIVE_INFINITY : toBusinessMinutes(draw.closeTimeSort) - toBusinessMinutes(getCurrentTimeMinutes());

// Sorteo abierto más cercano a su cierre; sirve de referencia para ordenar las listas.
export function getNearestOpenDrawId(draws: DrawOrderFields[]): string | null {
  const open = draws.filter((draw) => !(draw.results && draw.results.length > 0) && !hasDrawClosedByTime(draw));
  open.sort((a, b) => minutesUntilClose(a) - minutesUntilClose(b));
  return open[0]?.id ?? null;
}

// Orden: abierto más próximo a cerrar, últimos 3 con resultados, pendientes, y resultados más antiguos.
export function sortDrawsByActivity<T extends DrawOrderFields>(draws: T[], nearestOpenId: string | null = getNearestOpenDrawId(draws)): T[] {
  const hasResults = (draw: T) => !!draw.results && draw.results.length > 0;
  const withResults = draws
    .filter(hasResults)
    .sort((a, b) => (b.resultsEnteredAt ?? 0) - (a.resultsEnteredAt ?? 0) || (b.drawTimeSort ?? 0) - (a.drawTimeSort ?? 0));
  const pending = draws.filter((draw) => !hasResults(draw));
  const closed = pending
    .filter((draw) => hasDrawClosedByTime(draw))
    .sort((a, b) => toBusinessMinutes(b.closeTimeSort ?? 0) - toBusinessMinutes(a.closeTimeSort ?? 0));
  const open = pending
    .filter((draw) => !hasDrawClosedByTime(draw))
    .sort((a, b) => minutesUntilClose(a) - minutesUntilClose(b));

  const top = open.find((draw) => draw.id === nearestOpenId);
  // Tres lugares bajo el activo (o al inicio): primero los sorteos cerrados sin resultados, luego los resultados más recientes.
  const recentClosed = closed.slice(0, 3);
  const recentResults = withResults.slice(0, 3 - recentClosed.length);
  const farOpen = open.filter((draw) => draw !== top);
  return [
    ...(top ? [top] : []),
    ...recentClosed,
    ...recentResults,
    ...farOpen,
    ...closed.slice(3),
    ...withResults.slice(recentResults.length),
  ];
}
