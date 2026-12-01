import type { Entry } from '../store/useStore';
import type { DrawEntryGroup } from './ticketUtils';

export function isChanceSale(entries: Entry[]): boolean {
  return entries.length > 0 && entries.every(entry => entry.type === 'CHANCE' && /^\d{2}$/.test(entry.number));
}

export function validateSaleGroups(drawIds: string[], groups: DrawEntryGroup[]): void {
  if (drawIds.length !== 1 || groups.length !== 1 || groups[0].drawId !== drawIds[0]) {
    throw new Error('Cada venta debe corresponder a un solo sorteo.');
  }
  if (!isChanceSale(groups[0].entries)) throw new Error('Solo se venden chances de dos cifras.');
}
