import React, { useMemo, useRef, useState } from 'react';
import { Share2, Receipt, Trophy, Percent, TrendingUp, Ticket as TicketIcon, Users } from 'lucide-react';
import { useStore } from '../store/useStore';
import { cn, formatAMPM, formatCurrency, getBusinessDate } from '../utils/helpers';
import { calculateTicketPayoutForDraw, calculateTicketSalesForDraw } from '../utils/ticketUtils';
import { hasCompleteDrawResults } from '../utils/drawUtils';
import { exportNodeAsPng } from '../utils/shareImage';
import { shareGeneratedImage } from '../utils/shareGeneratedImage';

interface Row {
  id: string;
  label: string;
  sales: number;
  utility: number;
}

interface DashboardData {
  sales: number;
  prizes: number;
  commission: number;
  utility: number;
  ticketCount: number;
  sellers: Row[];
  draws: Row[];
}

const money = (value: number) => `${value < 0 ? '−' : ''}$${formatCurrency(Math.abs(value))}`;

function useDashboardData(scopeUserId: string | null): DashboardData {
  const { tickets, users, draws, settings } = useStore();
  return useMemo(() => {
    const today = getBusinessDate();
    const bySeller = new Map<string, Row>();
    const byDraw = new Map<string, Row>();
    let sales = 0;
    let prizes = 0;
    let commission = 0;
    let ticketCount = 0;

    tickets.forEach((ticket) => {
      if (typeof ticket.timestamp !== 'number' || getBusinessDate(ticket.timestamp) !== today) return;
      if (scopeUserId && ticket.userId !== scopeUserId) return;
      const sellerId = ticket.userId || ticket.sellerId || 'unknown';
      const sellerName = users.find((user) => user.id === ticket.userId)?.name || ticket.sellerName || 'Usuario';
      const rate = typeof ticket.commissionRateApplied === 'number'
        ? ticket.commissionRateApplied
        : (users.find((user) => user.sellerId === ticket.sellerId)?.commission ?? settings.commissionRate);
      let ticketSales = 0;

      draws.filter((draw) => ticket.drawIds?.includes(draw.id)).forEach((draw) => {
        const drawSales = calculateTicketSalesForDraw(ticket, draw.id);
        if (drawSales <= 0) return;
        const drawPrizes = hasCompleteDrawResults(draw) ? calculateTicketPayoutForDraw(ticket, draw, settings) : 0;
        const drawCommission = drawSales * rate;
        const drawUtility = drawSales - drawPrizes - drawCommission;

        const seller = bySeller.get(sellerId) ?? { id: sellerId, label: sellerName, sales: 0, utility: 0 };
        seller.sales += drawSales;
        seller.utility += drawUtility;
        bySeller.set(sellerId, seller);

        const drawRow = byDraw.get(draw.id) ?? {
          id: draw.id,
          label: `${draw.name}${draw.drawTime ? ` ${formatAMPM(draw.drawTime)}` : ''}`,
          sales: 0,
          utility: 0,
        };
        drawRow.sales += drawSales;
        drawRow.utility += drawUtility;
        byDraw.set(draw.id, drawRow);

        sales += drawSales;
        prizes += drawPrizes;
        commission += drawCommission;
        ticketSales += drawSales;
      });
      if (ticketSales > 0) ticketCount += 1;
    });

    const bySales = (a: Row, b: Row) => b.sales - a.sales;
    return {
      sales,
      prizes,
      commission,
      utility: sales - prizes - commission,
      ticketCount,
      sellers: [...bySeller.values()].sort(bySales),
      draws: [...byDraw.values()].sort(bySales),
    };
  }, [tickets, users, draws, settings, scopeUserId]);
}

const DashboardReceipt = React.forwardRef<HTMLDivElement, { data: DashboardData; date: string; time: string; scopeLabel: string }>(
  ({ data, date, time, scopeLabel }, ref) => (
    <div ref={ref} className="w-[600px] bg-white p-8 font-sans text-slate-900">
      <div className="flex items-start justify-between border-b border-slate-200 pb-4">
        <div>
          <h1 className="text-xl font-black uppercase tracking-tight">LottoSystem</h1>
          <p className="mt-1 text-xs font-bold uppercase tracking-widest text-slate-500">¿Cómo va el negocio?</p>
          <p className="mt-1 text-xs font-black uppercase tracking-widest text-slate-700">{scopeLabel}</p>
        </div>
        <div className="text-right text-xs font-bold text-slate-600">
          <p>{date}</p>
          <p className="mt-1">Corte {time}</p>
        </div>
      </div>

      <div className={cn('mt-4 rounded-lg px-5 py-5 text-center text-white', data.utility >= 0 ? 'bg-emerald-700' : 'bg-rose-700')}>
        <p className="text-xs font-black uppercase tracking-widest text-white/80">Utilidad de hoy</p>
        <p className="mt-1 text-4xl font-black">{money(data.utility)}</p>
      </div>

      <div className="mt-3 grid grid-cols-4 gap-2 text-center">
        <Stat label="Ventas" value={`$${formatCurrency(data.sales)}`} color="text-slate-900" />
        <Stat label="Premios" value={money(data.prizes)} color="text-rose-700" />
        <Stat label="Comisión" value={money(data.commission)} color="text-blue-700" />
        <Stat label="Tickets" value={String(data.ticketCount)} color="text-slate-900" />
      </div>

    </div>
  ),
);
DashboardReceipt.displayName = 'DashboardReceipt';

const Stat: React.FC<{ label: string; value: string; color: string }> = ({ label, value, color }) => (
  <div className="rounded-lg border border-slate-200 px-2 py-3">
    <p className="text-[9px] font-black uppercase tracking-widest text-slate-500">{label}</p>
    <p className={cn('mt-1 text-base font-black', color)}>{value}</p>
  </div>
);

const Card: React.FC<{ icon: React.ReactNode; label: string; value: string; color: string }> = ({ icon, label, value, color }) => (
  <div className="rounded-xl border border-white/10 bg-white/5 p-3">
    <div className="flex items-center gap-1.5 text-[9px] font-black uppercase tracking-widest text-slate-400">{icon}{label}</div>
    <p className={cn('mt-2 text-lg font-black', color)}>{value}</p>
  </div>
);

const DarkRanking: React.FC<{ title: string; rows: Row[] }> = ({ title, rows }) => (
  <section className="space-y-1">
    <h3 className="px-1 text-[10px] font-black uppercase tracking-widest text-slate-400">{title}</h3>
    {rows.length === 0 ? (
      <p className="px-3 py-4 text-center text-xs font-bold text-slate-500">Aún no hay ventas hoy.</p>
    ) : rows.map((row, index) => (
      <div key={row.id} className="flex items-center justify-between rounded-lg bg-white/5 px-3 py-2">
        <span className="flex min-w-0 items-center gap-2 text-xs font-bold text-slate-200">
          <span className="w-4 text-[10px] text-slate-500">{index + 1}</span>
          <span className="truncate">{row.label}</span>
        </span>
        <span className="ml-2 shrink-0 text-xs font-black text-white">${formatCurrency(row.sales)}</span>
      </div>
    ))}
  </section>
);

export const DashboardPage: React.FC = () => {
  const currentUser = useStore((state) => state.currentUser);
  const users = useStore((state) => state.users);
  const [scope, setScope] = useState<'global' | 'user'>('global');
  const [selectedUserId, setSelectedUserId] = useState('');
  const sortedUsers = useMemo(() => [...users].sort((a, b) => a.name.localeCompare(b.name, 'es', { sensitivity: 'base' })), [users]);
  const scopeUserId = scope === 'user' ? (selectedUserId || sortedUsers[0]?.id || null) : null;
  const scopeUser = scopeUserId ? sortedUsers.find((user) => user.id === scopeUserId) : undefined;
  const scopeLabel = scopeUser ? `Usuario: ${scopeUser.name}` : 'Global';
  const data = useDashboardData(scopeUserId);
  const receiptRef = useRef<HTMLDivElement>(null);
  const [isSharing, setIsSharing] = useState(false);
  const date = getBusinessDate();
  const time = formatAMPM(new Date().toTimeString().slice(0, 5));

  if (currentUser?.role !== 'CEO') return null;

  const handleShare = async () => {
    if (!receiptRef.current) return;
    setIsSharing(true);
    try {
      const dataUrl = await exportNodeAsPng(receiptRef.current, {
        style: { textRendering: 'geometricPrecision', WebkitFontSmoothing: 'antialiased' },
      });
      await shareGeneratedImage({
        dataUrl,
        fileName: `panel-negocio-${date}.png`,
        title: `Panel LottoSystem - ${date}`,
        text: `¿Cómo va el negocio? ${date} ${time}\n${scopeLabel}\nUtilidad: ${money(data.utility)}\nVentas: $${formatCurrency(data.sales)}\n*${(currentUser?.name || currentUser?.username || 'USUARIO').toUpperCase()}*`,
        dialogTitle: 'Compartir panel del negocio',
      });
    } catch (error) {
      if (error instanceof DOMException && error.name === 'AbortError') return;
      console.error('Error al compartir el panel:', error);
      alert('No se pudo generar o compartir la imagen del panel.');
    } finally {
      setIsSharing(false);
    }
  };

  return (
    <div className="h-full overflow-y-auto overflow-x-hidden bg-[#170d2c] px-3 py-4 pb-24 text-white">
      <div className="fixed left-[-9999px] top-0">
        <DashboardReceipt ref={receiptRef} data={data} date={date} time={time} scopeLabel={scopeLabel} />
      </div>

      <div className="flex items-center justify-between gap-2 border-b border-white/10 pb-3">
        <div className="min-w-0">
          <h2 className="text-sm font-black uppercase text-white">¿Cómo va el negocio?</h2>
          <p className="mt-1 text-[10px] font-bold text-slate-400">{date} · Corte {time}</p>
        </div>
        <button
          type="button"
          onClick={handleShare}
          disabled={isSharing}
          aria-label="Compartir panel como imagen"
          className="flex h-9 shrink-0 items-center justify-center gap-1 rounded-lg border border-white/10 bg-white/5 px-3 text-[10px] font-black text-white active:scale-95 disabled:opacity-50"
        >
          <Share2 size={14} />
          {isSharing ? 'Generando...' : 'Compartir'}
        </button>
      </div>

      <div className="mt-3 flex items-center gap-2">
        <div className="flex rounded-lg border border-white/10 bg-white/5 p-0.5">
          {([['global', 'Global'], ['user', 'Por usuario']] as const).map(([id, label]) => (
            <button
              key={id}
              type="button"
              onClick={() => setScope(id)}
              aria-pressed={scope === id}
              className={cn(
                'h-8 rounded-md px-3 text-[10px] font-black uppercase tracking-wide transition-colors',
                scope === id ? 'bg-white text-violet-950' : 'text-slate-300',
              )}
            >
              {label}
            </button>
          ))}
        </div>
        {scope === 'user' && (
          <select
            aria-label="Usuario"
            value={scopeUserId ?? ''}
            onChange={(event) => setSelectedUserId(event.target.value)}
            className="h-9 min-w-0 flex-1 rounded-lg border border-white/10 bg-[#25173f] px-2 text-xs font-bold text-white outline-none focus:border-brand-primary"
          >
            {sortedUsers.map((user) => <option key={user.id} value={user.id}>{user.name}</option>)}
          </select>
        )}
      </div>

      <div className={cn('mt-4 rounded-2xl border p-4 text-center', data.utility >= 0 ? 'border-emerald-400/30 bg-emerald-500/15' : 'border-rose-400/30 bg-rose-500/15')}>
        <p className={cn('flex items-center justify-center gap-1.5 text-[10px] font-black uppercase tracking-widest', data.utility >= 0 ? 'text-emerald-200' : 'text-rose-200')}>
          <TrendingUp size={13} /> Utilidad de hoy
        </p>
        <p className="mt-1 text-4xl font-black text-white">{money(data.utility)}</p>
      </div>

      <div className="mt-3 grid grid-cols-2 gap-2">
        <Card icon={<Receipt size={12} />} label="Ventas brutas" value={`$${formatCurrency(data.sales)}`} color="text-white" />
        <Card icon={<Trophy size={12} />} label="Premios" value={money(data.prizes)} color="text-rose-300" />
        <Card icon={<Percent size={12} />} label="Comisión" value={money(data.commission)} color="text-blue-300" />
        <Card icon={<TicketIcon size={12} />} label="Tickets" value={String(data.ticketCount)} color="text-white" />
      </div>

      {!scopeUser && (
        <div className="mt-3 flex items-center gap-2 rounded-xl border border-white/10 bg-white/5 px-3 py-2 text-[10px] font-black uppercase tracking-widest text-slate-300">
          <Users size={13} /> {data.sellers.length} {data.sellers.length === 1 ? 'usuario ha vendido' : 'usuarios han vendido'} hoy
        </div>
      )}

      <div className="mt-4 space-y-4">
        {!scopeUser && <DarkRanking title="Ventas por usuario" rows={data.sellers} />}
        <DarkRanking title="Ventas por sorteo" rows={data.draws} />
      </div>
    </div>
  );
};
