import React, { useMemo, useState } from 'react';
import { useStore } from '../store/useStore';
import { BarChart3, TrendingUp, Hash, CheckCircle2 } from 'lucide-react';
import { StatsDrawCard } from './Stats/StatsDrawCard';
import { motion, AnimatePresence } from 'motion/react';
import { cn, formatCurrency, getDrawStatus, getNearestOpenDrawId, sortDrawsByActivity } from '../utils/helpers';
import { useMinuteTick } from '../utils/useMinuteTick';
import { softRefresh } from '../utils/softRefresh';
import { PullToRefresh } from './PullToRefresh';
import { calculateTicketSalesForDraw, getEntriesForDraw } from '../utils/ticketUtils';

export const StatsDashboard: React.FC = () => {
  const { tickets: allTickets, draws, currentUser } = useStore();
  const isCEO = currentUser?.role === 'CEO';
  const [showGlobal, setShowGlobal] = useState(false);
  const clockTick = useMinuteTick();

  const tickets = useMemo(
    () => (isCEO && showGlobal ? allTickets : allTickets.filter(t => t.userId === currentUser?.id)),
    [allTickets, isCEO, showGlobal, currentUser?.id]
  );

  const stats = useMemo(() => {
    const pricePerTime = useStore.getState().settings.pricePerTime || 1;

    // Total sales (all types)
    const totalSales = tickets.reduce((sum, t) => sum + t.total, 0);
    
    // Total "times" sold (only CHANCE entries)
    const totalTimesSold = tickets.reduce((sum, t) => {
      return sum + (t.drawIds || []).reduce((drawSum, drawId) => {
        return drawSum + getEntriesForDraw(t, drawId).reduce((entrySum, entry) => {
          if (entry.type === 'CHANCE') {
            return entrySum + entry.pieces;
          }
          return entrySum;
        }, 0);
      }, 0);
    }, 0);

    // Group tickets by draw
    const activeStats = draws.map(draw => {
      const drawTickets = tickets.filter(t => t.drawIds?.includes(draw.id));
      const soldAmount = Number(drawTickets.reduce((sum, t) => sum + calculateTicketSalesForDraw(t, draw.id), 0).toFixed(2));
      const timesSold = drawTickets.reduce((sum, t) => {
        return sum + (getEntriesForDraw(t, draw.id).reduce((eSum, e) => {
          if (e.type === 'CHANCE') {
            return eSum + e.pieces;
          }
          return eSum;
        }, 0) || 0);
      }, 0);
      const prizes = drawTickets.reduce((sum, t) => 
        sum + (getEntriesForDraw(t, draw.id).reduce((eSum, e) => eSum + (e.prize || 0), 0) || 0), 0
      );

      return { 
        ...draw, 
        soldAmount, 
        timesSold, 
        prizes,
        tickets: drawTickets,
        status: getDrawStatus(draw),
        isActive: soldAmount > 0
      };
    }).filter(d => d.isActive);

    const lastActivity = (draw: { tickets: { timestamp: number }[] }) =>
      draw.tickets.reduce((max, ticket) => Math.max(max, ticket.timestamp || 0), 0);
    const ordered = sortDrawsByActivity(activeStats, getNearestOpenDrawId(draws.filter((draw) => draw.isActive)));
    const byRecent = [...activeStats].sort((a, b) => lastActivity(b) - lastActivity(a));
    const latestTicket = byRecent[0]?.tickets.reduce((best, ticket) => (ticket.timestamp > best.timestamp ? ticket : best));
    const latestIds = new Set(latestTicket?.drawIds || []);
    const pinned = byRecent.filter((item) => latestIds.has(item.id));
    byRecent.forEach((item) => {
      if (pinned.length < 2 && !pinned.includes(item)) pinned.push(item);
    });
    const pinnedIds = new Set(pinned.map((item) => item.id));
    const drawStats = [...pinned, ...ordered.filter((item) => !pinnedIds.has(item.id))];

    // Total commission (independent income)
    const totalCommission = tickets.reduce((sum, t) => sum + (t.commission || 0), 0);

    return { totalSales, totalTimesSold, totalCommission, drawStats };
  }, [tickets, draws, clockTick]);

  return (
    <div className="relative flex flex-col h-full bg-[#170d2c] text-white select-none overflow-hidden">
      {isCEO && (
        <div className="absolute top-1 right-3 z-10 flex rounded-md border border-white/10 bg-[#170d2c]/90 p-px">
          {[{ id: false, label: 'Local' }, { id: true, label: 'Global' }].map(opt => (
            <button
              key={opt.label}
              type="button"
              onClick={() => setShowGlobal(opt.id)}
              className={cn(
                'px-1.5 h-3.5 rounded text-[8px] font-black uppercase tracking-widest leading-none transition-colors',
                showGlobal === opt.id ? 'bg-white/15 text-white' : 'text-slate-500'
              )}
            >
              {opt.label}
            </button>
          ))}
        </div>
      )}
      <PullToRefresh 
        onRefresh={async () => { softRefresh(); }}
        className="flex-1 px-3 py-4 pb-24"
      >
        {/* Draw List */}
        <div className="space-y-1">
          <AnimatePresence mode="popLayout">
            {stats.drawStats.length > 0 ? (
              stats.drawStats.map((draw) => (
                <motion.div
                  key={draw.id}
                  layout
                  initial={{ opacity: 0, y: 10 }}
                  animate={{ opacity: 1, y: 0 }}
                  exit={{ opacity: 0, scale: 0.95 }}
                  transition={{ duration: 0.2 }}
                >
                  <StatsDrawCard 
                    draw={draw} 
                    tickets={draw.tickets} 
                    reportScope={showGlobal ? 'global' : 'local'}
                  />
                </motion.div>
              ))
            ) : (
              <motion.div 
                initial={{ opacity: 0 }}
                animate={{ opacity: 1 }}
                className="flex flex-col items-center justify-center py-12 opacity-40"
              >
                <div className="w-12 h-12 bg-white/5 rounded-full flex items-center justify-center mb-3">
                  <BarChart3 size={24} />
                </div>
                <p className="text-[10px] font-black uppercase tracking-widest">No hay ventas registradas</p>
              </motion.div>
            )}
          </AnimatePresence>
        </div>
      </PullToRefresh>
    </div>
  );
};
