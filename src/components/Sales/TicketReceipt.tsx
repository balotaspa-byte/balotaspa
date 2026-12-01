import React from 'react';
import { Draw, Ticket as TicketType, useStore } from '../../store/useStore';
import { calculateEntryPrize } from '../../utils/prizeCalculator';
import { format } from 'date-fns';
import { es } from 'date-fns/locale';
import QRCode from 'react-qr-code';
import { AlertCircle, TrendingUp } from 'lucide-react';
import { formatAMPM, formatCurrency, formatPlayNumberForDisplay, getCustomerDisplayName } from '../../utils/helpers';
import { normalizeTicketDrawEntries } from '../../utils/ticketUtils';
import { getPrizePositionLabel, hasCompleteDrawResults } from '../../utils/drawUtils';

interface TicketReceiptProps {
  ticket: TicketType;
  drawsOverride?: Draw[];
  useStoredPrizes?: boolean;
}

export const TicketReceipt: React.FC<TicketReceiptProps> = ({ ticket, drawsOverride, useStoredPrizes = false }) => {
  const currentDraws = useStore(state => state.draws);
  const draws = drawsOverride || currentDraws;
  const settings = useStore(state => state.settings);
  const drawGroups = normalizeTicketDrawEntries(ticket);

  const calculateEntryPrizeForDraw = (entry: any, draw: any) => {
    if (useStoredPrizes) return { prize: Number(entry.prize || 0), winningPosition: entry.winningPosition };
    return draw ? calculateEntryPrize(entry, draw, settings) : { prize: Number(entry.prize || 0), winningPosition: entry.winningPosition };
  };

  const drawSections = drawGroups.map((group) => {
    const draw = draws.find((item) => item.id === group.drawId);
    const drawResultsAvailable = !!draw && hasCompleteDrawResults(draw);
    const winningEntries = drawResultsAvailable
      ? group.entries.map((entry) => ({
          entry,
          outcome: calculateEntryPrizeForDraw(entry, draw),
        }))
      : [];
    const storedPrize = group.entries.reduce((sum, entry) => sum + Number(entry.prize || 0), 0);
    const drawPrize = useStoredPrizes || !drawResultsAvailable
      ? storedPrize
      : winningEntries.reduce((sum, item) => sum + item.outcome.prize, 0);

    return {
      group,
      draw,
      drawResultsAvailable,
      winningEntries,
      drawPrize,
    };
  });
  const sectionPrizeTotal = drawSections.reduce((sum, section) => sum + section.drawPrize, 0);
  const totalPrize = sectionPrizeTotal || (drawSections.length === 1 && !drawSections[0].drawResultsAvailable ? Number(ticket.totalPrize || 0) : 0);
  const hasPrize = totalPrize > 0;

    const getEntryTypeAbbr = (type: string): 'CH' | 'PL' | 'BL' | 'BE' => {
    if (type === 'PALÉ') return 'PL';
    if (type === 'BILLETE_ESPECIAL') return 'BE';
    if (type === 'BILLETE') return 'BL';
    return 'CH';
  };

  return (
    <div className="flex min-h-[600px] w-full flex-col gap-5 bg-white px-5 py-7 font-sans text-slate-900 shadow-sm">
      <div className="flex items-start justify-between gap-4">
        <div>
          <h1 className="text-[32px] font-black leading-none tracking-tight text-violet-700">LOTTOPRO</h1>
          <p className="mt-1 text-[10px] font-black uppercase tracking-[0.2em] text-slate-400">Comprobante</p>
          <div className="mt-5 space-y-2 text-xs">
            <p><span className="mr-5 text-slate-500">FECHA:</span><strong>{format(ticket.timestamp, "d/M/yyyy")}</strong></p>
            <p><span className="mr-5 text-slate-500">HORA:</span><strong>{format(ticket.timestamp, "h:mm:ss a", { locale: es })}</strong></p>
          </div>
        </div>
        <div className="rounded-2xl border border-slate-100 p-2 shadow-sm">
          <QRCode value={ticket.id} size={82} level="H" />
        </div>
      </div>

      {hasPrize && (
        <div className="rounded-2xl border-2 border-amber-400 bg-amber-100 px-5 py-4 text-center shadow-sm">
          <p className="text-[10px] font-black uppercase tracking-[0.2em] text-amber-700">¡Ganador!</p>
          <p className="mt-1 text-2xl font-black text-amber-900">Premio total: ${formatCurrency(totalPrize)}</p>
        </div>
      )}

      <div className="space-y-2 border-y border-dashed border-slate-200 py-3">
        <div className="flex items-center justify-between gap-3 text-sm">
          <span>CLIENTE:</span>
          <span className="text-right font-black uppercase">{getCustomerDisplayName(ticket.customerName, ticket.sequenceNumber, ticket.id)}</span>
        </div>
        <div className="flex items-center justify-between gap-3 text-sm">
          <span>VENDEDOR:</span>
          <span className="text-right font-black uppercase">{ticket.sellerName || '---'}</span>
        </div>
      </div>

      <div className="space-y-5">
        {drawSections.map(({ group, draw, drawResultsAvailable, winningEntries, drawPrize }, idx) => {
          const drawName = group.drawName || 'Sorteo';
          const drawTime = draw?.drawTime;
          const drawHasPrize = drawPrize > 0;
          
          return (
            <div key={idx} className="space-y-2">
              <div className="flex items-center gap-2 border-b border-violet-200 pb-2 text-violet-700">
                <TrendingUp size={16} aria-hidden="true" />
                {drawTime && <span className="text-[10px] font-black">{formatAMPM(drawTime)}</span>}
                <span className="min-w-0 text-xs font-black uppercase tracking-tight">{drawName}</span>
                {drawHasPrize && (
                  <span className="ml-auto text-[10px] font-black uppercase text-emerald-700">
                    Premio: ${formatCurrency(drawPrize)}
                  </span>
                )}
              </div>
              {drawResultsAvailable && draw?.results && (
                <div className="grid grid-cols-3 gap-1.5 rounded-xl border border-amber-100 bg-slate-50 p-2 sm:grid-cols-5">
                  {draw.results.map((result, resultIndex) => (
                    <div key={resultIndex} className="flex min-w-0 flex-col items-center rounded-md bg-white px-1.5 py-1 text-center">
                      <span className="text-[8px] font-black uppercase text-slate-400">{getPrizePositionLabel(resultIndex)} premio</span>
                      <span className={`max-w-full truncate text-sm font-black ${resultIndex === 0 ? 'text-amber-700' : resultIndex === 2 ? 'text-orange-600' : 'text-slate-500'}`}>{result}</span>
                    </div>
                  ))}
                </div>
              )}
              <table className="w-full table-fixed text-left">
                <colgroup>
                  <col className="w-[40%]" />
                  <col className="w-[18%]" />
                  <col className="w-[14%]" />
                  <col />
                </colgroup>
                <thead>
                  <tr className="text-[9px] font-black uppercase text-slate-400">
                    <th className="py-2">Número</th>
                    <th className="py-2 text-center">Tipo</th>
                    <th className="py-2 text-center">Pzs</th>
                    <th className="py-2 text-right">Monto</th>
                  </tr>
                </thead>
                <tbody className="divide-y divide-slate-100">
                  {group.entries.map((entry, eIdx) => {
                    const { prize: entryPrizeInDraw, winningPosition: position } = calculateEntryPrizeForDraw(entry, draw);
                    
                    return (
                      <tr key={eIdx} className={`text-sm ${entryPrizeInDraw > 0 ? 'bg-amber-50' : ''}`}>
                        <td className={`py-2 font-black tracking-wider ${entryPrizeInDraw > 0 ? 'text-orange-700' : ''}`}>
                          {formatPlayNumberForDisplay(entry.number, entry.type)}
                          {position && (
                            <span className="ml-1 text-[8px] font-black uppercase text-violet-700">({position})</span>
                          )}
                          {entryPrizeInDraw > 0 && (
                            <span className="ml-1 inline-block whitespace-nowrap rounded bg-amber-100 px-1 text-[9px] font-black leading-4 text-orange-700">
                              ${formatCurrency(entryPrizeInDraw)}
                            </span>
                          )}
                        </td>
                        <td className="py-2 text-center text-[10px] font-bold uppercase text-slate-500">{getEntryTypeAbbr(entry.type)}</td>
                        <td className="py-2 text-center font-bold text-slate-500">x{entry.pieces}</td>
                        <td className="py-2 text-right font-black text-slate-900">${formatCurrency(entry.amount)}</td>
                      </tr>
                    );
                  })}
                </tbody>
              </table>

              <div className="flex items-center justify-between gap-3 pt-1">
                <p className="text-[9px] font-bold uppercase text-slate-500">TX: {ticket.id.substring(0, 8).toUpperCase()}</p>
                <p className="text-right text-[10px] font-black uppercase text-slate-900">Subtotal: ${formatCurrency(group.subtotal)}</p>
              </div>
            </div>
          );
        })}
      </div>

      <div className="mt-auto border-t border-dashed border-slate-300 pt-5">
        <div className="flex items-center justify-between rounded-2xl bg-violet-700 px-5 py-4 shadow-lg shadow-violet-700/20">
          <span className="text-sm font-black uppercase tracking-widest text-white">Total:</span>
          <span className="text-3xl font-black text-white">${formatCurrency(ticket.total)}</span>
        </div>
      </div>

      <div className="flex items-start gap-3 rounded-2xl border border-slate-100 bg-slate-50 px-4 py-4">
        <AlertCircle size={16} className="mt-0.5 shrink-0 text-amber-500" />
        <p className="text-center text-[11px] font-bold leading-relaxed text-slate-700">
          <span className="font-black text-rose-700">IMPORTANTE:</span> Sin comprobante no se pagan premios.
        </p>
      </div>

      <div className="pb-1 text-center">
        <p className="text-[10px] font-black uppercase italic tracking-[0.3em] text-slate-400">¡Gracias por su compra!</p>
      </div>
    </div>
  );
};
