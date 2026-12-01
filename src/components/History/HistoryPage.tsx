import React, { useEffect, useMemo, useState } from 'react';
import { useStore, Ticket, Draw } from '../../store/useStore';
import { DrawHistoryCard } from './DrawHistoryCard';
import { motion, AnimatePresence } from 'motion/react';
import { BarChart3, Share2, Layers, Check, X, Loader2 } from 'lucide-react';
import { TicketModal } from '../TicketModal';
import { sortDrawsByActivity, getNearestOpenDrawId, getDrawStatus, getCustomerDisplayName, cn, formatCurrency } from '../../utils/helpers';
import { softRefresh } from '../../utils/softRefresh';
import { PullToRefresh } from '../PullToRefresh';
import { useMinuteTick } from '../../utils/useMinuteTick';
import {
  calculateTicketPayoutForDraw,
  calculateTicketSalesForDraw,
  getEntriesForDraw,
  getTicketSubtotalForDraw,
  normalizeTicketDrawEntries,
} from '../../utils/ticketUtils';
import { hasCompleteDrawResults } from '../../utils/drawUtils';
import { calculateEntryPrize } from '../../utils/prizeCalculator';

interface ShareOptionsProps {
  ticket: Ticket;
  onClose: () => void;
  onSelect: (ticket: Ticket) => void;
}

interface DrawHistoryItem {
  id: string;
  name: string;
  drawTime: string;
  closeTimeSort?: number;
  resultsEnteredAt?: number;
  updatedAt?: number;
  digitsMode: number;
  drawType?: Draw['drawType'];
  prizeCount?: number;
  status: 'open' | 'closed';
  totalSold: number;
  totalPrizes: number;
  tickets: Ticket[];
  results?: string[];
  isActive: boolean;
}

const ShareOptionsModal: React.FC<ShareOptionsProps> = ({ ticket, onClose, onSelect }) => {
  const [view, setView] = useState<'options' | 'select-draw'>('options');
  const draws = useStore((state) => state.draws);
  const settings = useStore((state) => state.settings);

  const handleShareFull = () => {
    onSelect(ticket);
  };

  const handleShareIndividual = (index: number) => {
    const drawId = ticket.drawIds[index];
    const drawName = ticket.drawNames[index];
    const draw = draws.find((item) => item.id === drawId);
    const drawEntries = normalizeTicketDrawEntries(ticket).filter((group) => group.drawId === drawId);
    const totalPrize = drawEntries.reduce((sum, group) => sum + group.entries.reduce((entrySum, entry) => {
      const prize = draw && hasCompleteDrawResults(draw)
        ? calculateEntryPrize(entry, draw, settings).prize
        : Number(entry.prize || 0);
      return entrySum + prize;
    }, 0), 0);
    const individualTicket: Ticket = {
      ...ticket,
      drawIds: [drawId],
      drawNames: [drawName],
      drawEntries,
      entries: getEntriesForDraw(ticket, drawId),
      total: getTicketSubtotalForDraw(ticket, drawId),
      totalPrize,
    };
    onSelect(individualTicket);
  };

  return (
    <div className="fixed inset-0 z-[110] flex items-center justify-center p-4 bg-black/90 backdrop-blur-md">
      <motion.div
        initial={{ opacity: 0, scale: 0.9 }}
        animate={{ opacity: 1, scale: 1 }}
        className="bg-[#25173f] w-full max-w-xs rounded-[2rem] border border-white/10 shadow-2xl overflow-hidden"
      >
        <div className="p-6">
          <div className="flex justify-between items-center mb-6">
            <h3 className="text-sm font-black text-white uppercase tracking-widest">Opciones de Compartido</h3>
            <button onClick={onClose} className="text-slate-500 hover:text-white transition-colors">
              <X size={20} />
            </button>
          </div>

          {view === 'options' ? (
            <div className="space-y-3">
              <button
                onClick={handleShareFull}
                className="w-full bg-white text-violet-950 py-4 rounded-2xl font-black text-[11px] uppercase tracking-widest flex items-center justify-center gap-2 shadow-lg shadow-brand-primary/20 active:scale-95 transition-transform"
              >
                <Layers size={16} />
                Compartir Ticket Completo
              </button>
              <button
                onClick={() => setView('select-draw')}
                className="w-full bg-white/5 text-slate-300 py-4 rounded-2xl font-black text-[11px] uppercase tracking-widest flex items-center justify-center gap-2 active:bg-white/10 transition-colors"
              >
                <Share2 size={16} />
                Compartir por Sorteo
              </button>
            </div>
          ) : (
            <div className="space-y-3">
              <p className="text-[10px] font-bold text-slate-500 uppercase tracking-widest mb-2">Seleccione un sorteo:</p>
              <div className="max-h-[200px] overflow-y-auto space-y-2 pr-1">
                {ticket.drawNames.map((name, idx) => (
                  <button
                    key={idx}
                    onClick={() => handleShareIndividual(idx)}
                    className="w-full bg-white/5 p-4 rounded-xl flex items-center justify-between border border-white/5 active:bg-brand-primary/10 active:border-brand-primary/30 transition-all group"
                  >
                    <span className="text-xs font-bold text-white group-active:text-brand-primary">{name}</span>
                    <div className="w-5 h-5 rounded-full border border-white/10 flex items-center justify-center group-active:border-brand-primary group-active:bg-brand-primary">
                      <Check size={10} className="text-white" />
                    </div>
                  </button>
                ))}
              </div>
              <button onClick={() => setView('options')} className="w-full mt-2 text-[10px] font-black text-slate-500 uppercase tracking-widest py-2">
                Volver
              </button>
            </div>
          )}
        </div>
      </motion.div>
    </div>
  );
};

export const HistoryPage: React.FC = () => {
  const clockTick = useMinuteTick();
  const { tickets: allTickets, draws, isTicketsRefreshing, currentUser, users } = useStore();
  const isCEO = currentUser?.role === 'CEO';
  const [viewUserId, setViewUserId] = useState<string | null>(null);
  const isReadOnly = !!viewUserId && viewUserId !== currentUser?.id;
  const viewedUserId = isReadOnly ? viewUserId : currentUser?.id;
  const tickets = useMemo(() => allTickets.filter((ticket) => ticket.userId === viewedUserId), [allTickets, viewedUserId]);
  const viewedTotals = useMemo(() => {
    const sales = tickets.reduce((sum, ticket) => sum + ticket.total, 0);
    const commission = Number(tickets.reduce((sum, ticket) => sum + (ticket.commission || 0), 0).toFixed(2));
    const prizes = tickets.reduce((sum, ticket) => sum + (ticket.totalPrize || 0), 0);
    return { sales, commission, prizes, utility: Number((sales - commission - prizes).toFixed(2)) };
  }, [tickets]);
  const [expandedDrawId, setExpandedDrawId] = useState<string | null>(null);
  const [previewTicket, setPreviewTicket] = useState<Ticket | null>(null);
  const [shareOptionsTicket, setShareOptionsTicket] = useState<Ticket | null>(null);
  const [cachedDrawHistory, setCachedDrawHistory] = useState<DrawHistoryItem[]>([]);

  const handleShareClick = (ticket: Ticket) => {
    if (ticket.drawIds && ticket.drawIds.length > 1) {
      setShareOptionsTicket(ticket);
    } else {
      setPreviewTicket(ticket);
    }
  };

  const ticketsByDraw = useMemo(() => {
    const grouped = new Map<string, Ticket[]>();
    tickets.forEach((ticket) => {
      (ticket.drawIds || []).forEach((drawId) => {
        const current = grouped.get(drawId);
        if (current) {
          current.push(ticket);
        } else {
          grouped.set(drawId, [ticket]);
        }
      });
    });
    return grouped;
  }, [tickets]);

  const sortedTicketsByDraw = useMemo(() => {
    const sorted = new Map<string, Ticket[]>();
    ticketsByDraw.forEach((drawTickets, drawId) => {
      const ordered = [...drawTickets].sort((a, b) => {
        const customerA = getCustomerDisplayName(a.customerName, a.sequenceNumber, a.id);
        const customerB = getCustomerDisplayName(b.customerName, b.sequenceNumber, b.id);
        if (customerA !== customerB) {
          return customerA.localeCompare(customerB, 'es', { sensitivity: 'base' });
        }
        return b.timestamp - a.timestamp;
      });
      sorted.set(drawId, ordered);
    });
    return sorted;
  }, [ticketsByDraw]);

  const drawHistoryFresh = useMemo(() => {
    const { settings } = useStore.getState();

    const grouped = draws
      .map((draw) => {
        const drawTickets = sortedTicketsByDraw.get(draw.id) || [];

        if (drawTickets.length === 0) {
          return null;
        }

        const totalSold = drawTickets.reduce((sum, ticket) => sum + calculateTicketSalesForDraw(ticket, draw.id), 0);

        let totalPrizes = 0;
        if (hasCompleteDrawResults(draw)) {
          drawTickets.forEach((ticket) => {
            totalPrizes += calculateTicketPayoutForDraw(ticket, draw, settings);
          });
        }

        return {
          ...draw,
          status: getDrawStatus(draw) === 'closed' ? 'closed' : 'open',
          totalSold,
          totalPrizes,
          tickets: drawTickets,
          isActive: totalSold > 0,
        } as DrawHistoryItem;
      })
      .filter((item): item is DrawHistoryItem => !!item && item.isActive);

    const ordered = sortDrawsByActivity(grouped, getNearestOpenDrawId(draws.filter((draw) => draw.isActive)));

    const lastActivity = new Map<string, number>();
    grouped.forEach((item) => {
      lastActivity.set(item.id, item.tickets.reduce((max, ticket) => Math.max(max, ticket.timestamp || 0), 0));
    });
    const byRecent = [...grouped].sort((a, b) => (lastActivity.get(b.id) ?? 0) - (lastActivity.get(a.id) ?? 0));
    const latestTicket = byRecent[0]?.tickets.reduce<Ticket | null>(
      (best, ticket) => (!best || ticket.timestamp > best.timestamp ? ticket : best),
      null,
    );
    const latestIds = new Set(latestTicket?.drawIds || []);
    const pinned = byRecent.filter((item) => latestIds.has(item.id));
    byRecent.forEach((item) => {
      if (pinned.length < 2 && !pinned.includes(item)) pinned.push(item);
    });
    const pinnedIds = new Set(pinned.map((item) => item.id));
    return [...pinned, ...ordered.filter((item) => !pinnedIds.has(item.id))];
  }, [draws, sortedTicketsByDraw, clockTick]);

  useEffect(() => {
    if (drawHistoryFresh.length > 0) {
      setCachedDrawHistory(drawHistoryFresh);
    }
  }, [drawHistoryFresh]);

  const drawHistoryStable = useMemo(() => {
    if (drawHistoryFresh.length > 0) {
      return drawHistoryFresh;
    }
    if (isTicketsRefreshing && cachedDrawHistory.length > 0) {
      return cachedDrawHistory;
    }
    return drawHistoryFresh;
  }, [drawHistoryFresh, isTicketsRefreshing, cachedDrawHistory]);

  useEffect(() => {
    if (expandedDrawId && !drawHistoryStable.some((draw) => draw.id === expandedDrawId)) {
      setExpandedDrawId(null);
    }
  }, [expandedDrawId, drawHistoryStable]);

  const handleToggleExpand = (id: string) => {
    setExpandedDrawId((prev) => (prev === id ? null : id));
  };

  return (
    <div className="flex flex-col h-full bg-[#170d2c] text-white select-none overflow-hidden">
      <PullToRefresh onRefresh={async () => { softRefresh(); }} className="flex-1 px-3 py-4 pb-24">
        {isCEO && (
          <div className="mb-2 space-y-2">
            <select
              value={isReadOnly ? viewUserId! : ''}
              onChange={(event) => setViewUserId(event.target.value || null)}
              className="h-9 w-full rounded-xl border border-white/10 bg-[#25173f] px-3 text-xs font-bold text-white outline-none"
            >
              <option value="">Mis ventas</option>
              {users
                .filter((user) => user.id !== currentUser?.id)
                .map((user) => <option key={user.id} value={user.id}>{user.name} (@{user.username})</option>)}
            </select>
            {isReadOnly && (
              <div className="grid grid-cols-4 gap-1.5">
                {[
                  { label: 'Ventas', value: viewedTotals.sales, color: 'text-white' },
                  { label: 'Comisión', value: viewedTotals.commission, color: 'text-orange-400' },
                  { label: 'Premios', value: viewedTotals.prizes, color: 'text-red-500' },
                  { label: 'Utilidad', value: viewedTotals.utility, color: viewedTotals.utility < 0 ? 'text-red-500' : 'text-[#22C55E]' },
                ].map((card) => (
                  <div key={card.label} className="rounded-xl border border-white/5 bg-[#25173f] px-2 py-2 text-center">
                    <p className="text-[8px] font-bold uppercase tracking-widest text-slate-500">{card.label}</p>
                    <p className={cn('text-[12px] font-black leading-tight', card.color)}>${formatCurrency(card.value)}</p>
                  </div>
                ))}
              </div>
            )}
          </div>
        )}

        <div className="mt-2 space-y-0.5">
          <AnimatePresence mode="popLayout">
            {drawHistoryStable.length > 0 ? (
              drawHistoryStable.map((draw) => {
                const isExpanded = expandedDrawId === draw.id;
                return (
                  <motion.div
                    key={draw.id}
                    layout
                    initial={{ opacity: 0, y: 10 }}
                    animate={{ opacity: 1, y: 0 }}
                    exit={{ opacity: 0, scale: 0.95 }}
                    transition={{ duration: 0.2 }}
                  >
                    <DrawHistoryCard
                      draw={draw}
                      isExpanded={isExpanded}
                      onToggle={() => handleToggleExpand(draw.id)}
                      onShare={handleShareClick}
                      readOnly={isReadOnly}
                    />
                  </motion.div>
                );
              })
            ) : isTicketsRefreshing ? (
              <motion.div initial={{ opacity: 0 }} animate={{ opacity: 1 }} className="flex flex-col items-center justify-center py-12 opacity-60">
                <Loader2 size={24} className="animate-spin mb-3 text-brand-primary" />
                <p className="text-[10px] font-black uppercase tracking-widest">Cargando historial...</p>
              </motion.div>
            ) : (
              <motion.div initial={{ opacity: 0 }} animate={{ opacity: 1 }} className="flex flex-col items-center justify-center py-12 opacity-40">
                <div className="w-12 h-12 bg-white/5 rounded-full flex items-center justify-center mb-3">
                  <BarChart3 size={24} />
                </div>
                <p className="text-[10px] font-black uppercase tracking-widest">No hay ventas registradas</p>
              </motion.div>
            )}
          </AnimatePresence>
        </div>
      </PullToRefresh>

      {shareOptionsTicket && (
        <ShareOptionsModal
          ticket={shareOptionsTicket}
          onClose={() => setShareOptionsTicket(null)}
          onSelect={(ticket) => {
            setPreviewTicket(ticket);
            setShareOptionsTicket(null);
          }}
        />
      )}

      {previewTicket && <TicketModal ticket={previewTicket} onClose={() => setPreviewTicket(null)} />}
    </div>
  );
};
