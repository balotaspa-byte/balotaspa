import type { Draw, Entry, Ticket } from '../store/useStore';
import type { DrawEntryGroup } from './ticketUtils';
import { getBusinessDateForTimestamp } from './businessDate';

export interface ScannedTicket {
  ticket: Ticket;
  drawSnapshots?: Draw[];
  useStoredPrizes?: boolean;
}

interface DocumentData {
  id: string;
  data: Record<string, unknown>;
}

function isEntry(value: unknown): value is Entry {
  if (!value || typeof value !== 'object') return false;
  const entry = value as Record<string, unknown>;
  return typeof entry.number === 'string' && typeof entry.type === 'string' &&
    typeof entry.amount === 'number' && Number.isFinite(entry.amount) &&
    typeof entry.pieces === 'number' && Number.isFinite(entry.pieces) &&
    (entry.prize === undefined || (typeof entry.prize === 'number' && Number.isFinite(entry.prize)));
}

function isDrawGroup(value: unknown): value is DrawEntryGroup {
  if (!value || typeof value !== 'object') return false;
  const group = value as Record<string, unknown>;
  return typeof group.drawId === 'string' && !!group.drawId &&
    typeof group.drawName === 'string' && Array.isArray(group.entries) &&
    group.entries.every(isEntry) && typeof group.subtotal === 'number' && Number.isFinite(group.subtotal);
}

export function getTicketIdFromQr(rawValue: string, origin: string): string | null {
  const value = rawValue.trim();
  if (!value) return null;

  let id = value;
  try {
    const parsedUrl = new URL(value, origin);
    const match = parsedUrl.pathname.match(/\/ticket\/([^/]+)\/?$/i);
    if (match?.[1]) id = decodeURIComponent(match[1]);
  } catch {
    return null;
  }
  return id !== '.' && id !== '..' && /^[^/?#\s]{1,150}$/.test(id) ? id : null;
}

export function resolveScannedTicket(
  ticketId: string,
  live: DocumentData | null,
  archives: DocumentData[],
  today: string,
): ScannedTicket {
  const matches = [...(live ? [live] : []), ...archives];
  if (matches.length === 0) throw new Error('No se encontró el ticket. Los tickets se eliminan después de 90 días cuando está activa la función de archivo.');
  if (matches.length > 1) throw new Error('Hay varios tickets con este identificador. No se puede verificar cuál corresponde al QR.');

  const record = matches[0].data;
  const isArchive = archives.length === 1;
  const snapshot = isArchive ? record.ticketSnapshot : record;
  if (!snapshot || typeof snapshot !== 'object' || Array.isArray(snapshot)) {
    throw new Error('El registro del ticket está incompleto o tiene un formato inválido.');
  }
  const data = snapshot as Record<string, unknown>;
  if (typeof data.userId !== 'string' || !data.userId ||
      typeof data.timestamp !== 'number' || !Number.isFinite(data.timestamp) ||
      !Number.isFinite(new Date(data.timestamp).getTime()) ||
      typeof data.total !== 'number' || !Number.isFinite(data.total) ||
      (!isArchive && (
        !Array.isArray(data.drawIds) || !data.drawIds.every((id: unknown) => typeof id === 'string') ||
        !Array.isArray(data.entries) || !data.entries.every(isEntry) ||
        (data.drawEntries !== undefined && (!Array.isArray(data.drawEntries) || !data.drawEntries.every(isDrawGroup)))
      ))) {
    throw new Error('El registro del ticket está incompleto o tiene un formato inválido.');
  }
  if (getBusinessDateForTimestamp(data.timestamp) > today) {
    throw new Error('El ticket tiene una fecha futura y no se puede verificar.');
  }
  if (!isArchive) {
    return { ticket: { ...data, id: ticketId } as Ticket, useStoredPrizes: getBusinessDateForTimestamp(data.timestamp) < today };
  }
  if (record.ticketId !== ticketId || record.userId !== data.userId ||
      typeof record.businessDate !== 'string' || record.businessDate !== getBusinessDateForTimestamp(data.timestamp) ||
      !Array.isArray(record.drawEntries) || record.drawEntries.length === 0 ||
      !record.drawEntries.every(isDrawGroup) ||
      !Array.isArray(record.drawSnapshots) ||
      !record.drawEntries.every((group: DrawEntryGroup) =>
        Array.isArray(record.drawSnapshots) &&
        record.drawSnapshots.some((draw: unknown) => !!draw && typeof draw === 'object' &&
          'id' in draw && draw.id === group.drawId && 'digitsMode' in draw && typeof draw.digitsMode === 'number' &&
          (!('results' in draw) || (Array.isArray(draw.results) && draw.results.every((result: unknown) => typeof result === 'string')))))) {
    throw new Error('El archivo del ticket está incompleto o tiene un formato inválido.');
  }
  const groups = record.drawEntries;
  return {
    ticket: {
      ...data,
      id: ticketId,
      drawIds: groups.map((group) => group.drawId),
      drawNames: groups.map((group) => group.drawName),
      drawId: groups[0].drawId,
      drawEntries: groups,
      entries: groups.flatMap((group) => group.entries),
    } as Ticket,
    drawSnapshots: record.drawSnapshots as Draw[],
    useStoredPrizes: true,
  };
}
