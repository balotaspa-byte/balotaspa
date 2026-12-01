import React, { useEffect, useMemo, useRef, useState } from 'react';
import { useStore } from '../store/useStore';
import { cn, formatAMPM, formatCurrency, getBusinessDate } from '../utils/helpers';
import { FileText, Receipt, Share2 } from 'lucide-react';
import { motion, AnimatePresence } from 'motion/react';
import { calculateTicketPayoutForDraw, calculateTicketSalesForDraw } from '../utils/ticketUtils';
import { hasCompleteDrawResults } from '../utils/drawUtils';
import { createSettlementPdf, shareReportPdf, type SettlementDrawSummary } from '../utils/shareReportPdf';
import { exportNodeAsPng } from '../utils/shareImage';
import { shareGeneratedImage } from '../utils/shareGeneratedImage';
import { SettlementReceipt } from './SettlementReceipt';

export const SettlementPage: React.FC = () => {
  const { tickets, users, draws, currentUser, settings } = useStore();
  const isCEO = currentUser?.role === 'CEO';
  const [scope, setScope] = useState<string>('local');
  const [isExporting, setIsExporting] = useState(false);
  const [isSharingImage, setIsSharingImage] = useState(false);
  const settlementRef = useRef<HTMLDivElement>(null);

  const otherUsers = useMemo(
    () => users.filter(u => u.id !== currentUser?.id).sort((a, b) => a.name.localeCompare(b.name)),
    [users, currentUser?.id]
  );
  const scopeUserId = scope === 'local' ? currentUser?.id : scope;
  const scopeLabel = scope === 'global'
    ? 'Global'
    : scope === 'local'
      ? (currentUser?.name || 'Administrador')
      : (users.find(u => u.id === scope)?.name || 'Usuario');

  const stats = useMemo(() => {
    const scoped = scope === 'global' && isCEO ? tickets : tickets.filter(t => t.userId === scopeUserId);
    let rawCommissionTotal = 0;
    let rawSalesTotal = 0;
    const drawsSummary = draws.reduce<SettlementDrawSummary[]>((summary, draw) => {
      const drawTickets = scoped.filter(ticket => ticket.drawIds?.includes(draw.id));
      const sales = drawTickets.reduce((sum, ticket) => sum + calculateTicketSalesForDraw(ticket, draw.id), 0);
      if (sales <= 0) return summary;

      const prizes = hasCompleteDrawResults(draw)
        ? drawTickets.reduce((sum, ticket) => sum + calculateTicketPayoutForDraw(ticket, draw, settings), 0)
        : 0;
      const commission = drawTickets.reduce((sum, ticket) => {
        const ticketSales = calculateTicketSalesForDraw(ticket, draw.id);
        const seller = users.find(user => user.sellerId === ticket.sellerId);
        const rate = typeof ticket.commissionRateApplied === 'number'
          ? ticket.commissionRateApplied
          : (seller?.commission ?? settings.commissionRate);
        return sum + ticketSales * rate;
      }, 0);
      const roundedSales = Number(sales.toFixed(2));
      const roundedPrizes = Number(prizes.toFixed(2));
      const roundedCommission = Number(commission.toFixed(2));
      rawCommissionTotal += commission;
      rawSalesTotal += sales;
      summary.push({
        drawId: draw.id,
        drawName: draw.name,
        drawTime: draw.drawTime ? formatAMPM(draw.drawTime) : '',
        sales: roundedSales,
        prizes: roundedPrizes,
        commission: roundedCommission,
        utility: Number((roundedSales - roundedPrizes - roundedCommission).toFixed(2)),
      });
      return summary;
    }, []);
    const totals = drawsSummary.reduce((sum, draw) => ({
      sales: sum.sales + draw.sales,
      prizes: sum.prizes + draw.prizes,
      commission: sum.commission + draw.commission,
      utility: sum.utility + draw.utility,
    }), { sales: 0, prizes: 0, commission: 0, utility: 0 });
    return {
      sales: Number(totals.sales.toFixed(2)),
      prizes: Number(totals.prizes.toFixed(2)),
      commission: Number(totals.commission.toFixed(2)),
      netProfit: Number(totals.utility.toFixed(2)),
      // El porcentaje se calcula sobre la comisión sin redondear a centavos, para que 13% se vea como 13%.
      commissionRate: rawSalesTotal > 0 ? rawCommissionTotal / rawSalesTotal * 100 : 0,
      draws: drawsSummary,
    };
  }, [tickets, users, draws, settings, scope, scopeUserId, isCEO]);

  const isLiquidationPositive = stats.netProfit >= 0;
  const businessDate = getBusinessDate();

  useEffect(() => {
    if (!isSharingImage || !settlementRef.current) return;
    const shareSettlementImage = async () => {
      try {
        const dataUrl = await exportNodeAsPng(settlementRef.current!, {
          pixelRatio: 3,
          style: { textRendering: 'geometricPrecision', WebkitFontSmoothing: 'antialiased' },
        });
        await shareGeneratedImage({
          dataUrl,
          fileName: `liquidacion-final-${businessDate}.png`,
          title: `Liquidacion final - ${businessDate}`,
          text: `Liquidacion final - ${businessDate}\nOperador: ${scopeLabel}`,
          dialogTitle: 'Compartir liquidacion como imagen',
        });
      } catch (error) {
        console.error('Error al generar o compartir la imagen de liquidación:', error);
        alert('No se pudo generar o compartir la imagen de liquidación.');
      } finally {
        setIsSharingImage(false);
        setIsExporting(false);
      }
    };
    void shareSettlementImage();
  }, [businessDate, isSharingImage, scopeLabel]);

  const handleShareSettlementImage = () => {
    if (!isCEO) return;
    setIsExporting(true);
    setIsSharingImage(true);
  };

  const handleShareSettlementPdf = async () => {
    if (!isCEO) return;
    setIsExporting(true);
    try {
      const bytes = await createSettlementPdf({
        operatorName: scopeLabel,
        date: businessDate,
        totals: {
          sales: stats.sales,
          prizes: stats.prizes,
          commission: stats.commission,
          utility: stats.netProfit,
        },
        draws: stats.draws,
      });
      await shareReportPdf(
        bytes,
        `liquidacion-final-${businessDate}.pdf`,
        `Liquidacion final - ${businessDate}`,
        `Liquidacion final - ${businessDate}\nOperador: ${scopeLabel}`,
        'Compartir liquidacion final',
      );
    } catch (error) {
      console.error('Error al generar o compartir la liquidación PDF:', error);
      alert('No se pudo generar o compartir el documento de liquidación.');
    } finally {
      setIsExporting(false);
    }
  };

  return (
    <div className="h-full flex flex-col bg-[#170d2c] text-white overflow-hidden">
      <div className="fixed left-[-9999px] top-0">
        <div ref={settlementRef}>
          <SettlementReceipt
            operatorName={scopeLabel}
            date={businessDate}
            draws={stats.draws}
            stats={{
              grossSales: stats.sales,
              prizes: stats.prizes,
              commission: stats.commission,
              netProfit: stats.netProfit,
            }}
          />
        </div>
      </div>
      <div className="flex-1 overflow-y-auto px-3 py-4 space-y-4 pb-24">
        <div className="flex items-center justify-between gap-2 border-b border-white/10 pb-3">
          <div className="min-w-0">
            <h2 className="text-sm font-black uppercase text-white">Liquidación final</h2>
            <p className="mt-1 text-[10px] font-bold text-slate-400">{new Date(`${businessDate}T12:00:00`).toLocaleDateString()}</p>
          </div>
          {isCEO && (
          <div className="flex shrink-0 items-center gap-2">
            <select
              value={scope}
              onChange={(e) => setScope(e.target.value)}
              aria-label="Liquidar usuario"
              className="h-7 rounded-lg border border-white/20 bg-[#170d2c] px-2 text-[10px] font-black uppercase tracking-widest text-slate-200 outline-none focus:border-brand-primary/80"
            >
              <option value="local">Mi cuenta</option>
              {otherUsers.map(u => <option key={u.id} value={u.id}>{u.name}</option>)}
              <option value="global">Todos</option>
            </select>
            <div className="flex items-center gap-1">
              <button
                type="button"
                aria-label={`Compartir liquidación de ${scopeLabel} como imagen`}
                title="Compartir como imagen"
                onClick={handleShareSettlementImage}
                disabled={isExporting}
                className="flex h-9 w-9 items-center justify-center rounded-lg border border-white/10 bg-white/5 text-white hover:bg-white/10 active:scale-95 disabled:opacity-50"
              >
                <Share2 size={16} />
              </button>
              <button
                type="button"
                aria-label={`Compartir liquidación de ${scopeLabel} como PDF`}
                title="Compartir como PDF"
                onClick={handleShareSettlementPdf}
                disabled={isExporting}
                className="flex h-9 items-center justify-center gap-1 rounded-lg border border-white/10 bg-white/5 px-2 text-[10px] font-black text-white hover:bg-white/10 active:scale-95 disabled:opacity-50"
              >
                <FileText size={13} />
                PDF
              </button>
            </div>
          </div>
          )}
        </div>

        <div className="space-y-1 px-1">
          <div className="flex items-center justify-between py-3">
            <span className="flex items-center gap-2 text-xs font-bold text-slate-300"><Receipt size={14} className="text-brand-primary" />Ventas brutas</span>
            <span className="text-sm font-black text-white">${formatCurrency(stats.sales)}</span>
          </div>
          <div className="flex items-center justify-between border-t border-white/5 py-3">
            <span className="text-xs font-bold text-slate-300">Premios</span>
            <span className="text-sm font-black text-rose-300">−${formatCurrency(stats.prizes)}</span>
          </div>
          <div className="flex items-center justify-between border-t border-white/5 py-3">
            <span className="text-xs font-bold text-slate-300">Comisión ({stats.sales > 0 ? `${Number(stats.commissionRate.toFixed(2))}%` : '0%'})</span>
            <span className="text-sm font-black text-blue-300">−${formatCurrency(stats.commission)}</span>
          </div>
        </div>

        <div className={cn(
          'flex items-center justify-between gap-3 rounded-xl border px-4 py-4',
          isLiquidationPositive ? 'border-emerald-400/20 bg-emerald-500/10' : 'border-rose-400/20 bg-rose-500/10'
        )}>
          <div>
            <p className="text-[9px] font-black uppercase tracking-widest text-slate-300">Utilidad</p>
            <p className="mt-1 text-[9px] font-bold text-slate-400">Ventas − premios − comisión</p>
          </div>
          <p className={cn('shrink-0 text-xl font-black', isLiquidationPositive ? 'text-emerald-300' : 'text-rose-300')}>
            {isLiquidationPositive ? '+' : '−'}${formatCurrency(Math.abs(stats.netProfit))}
          </p>
        </div>

        <section className="space-y-2">
          <h3 className="px-1 text-[10px] font-black uppercase tracking-widest text-slate-400">Resumen por sorteo</h3>
          {stats.draws.length > 0 ? (
            <div>
              <div className="grid grid-cols-[1.2fr_repeat(4,minmax(0,1fr))] gap-1 border-b border-white/10 pb-1 text-[8px] font-black uppercase text-slate-500">
                <span>Sorteo</span>
                <span className="text-right">Venta</span>
                <span className="text-right">Premio</span>
                <span className="text-right">Com.</span>
                <span className="text-right">Util.</span>
              </div>
              {stats.draws.map(draw => (
                <div key={draw.drawId} className="grid grid-cols-[1.2fr_repeat(4,minmax(0,1fr))] items-center gap-1 border-b border-white/5 py-2">
                  <span className="min-w-0 truncate text-[9px] font-black uppercase text-white">
                    {draw.drawName}{draw.drawTime ? ` ${draw.drawTime}` : ''}
                  </span>
                  <SettlementMetric value={draw.sales} color="text-white" />
                  <SettlementMetric value={draw.prizes} color="text-rose-300" />
                  <SettlementMetric value={draw.commission} color="text-blue-300" />
                  <SettlementMetric value={draw.utility} color={draw.utility >= 0 ? 'text-emerald-300' : 'text-rose-300'} />
                </div>
              ))}
            </div>
          ) : (
            <p className="px-3 py-4 text-center text-xs font-bold text-slate-500">
              No hay ventas por sorteo para esta fecha.
            </p>
          )}
        </section>
      </div>

      {/* Exporting Overlay */}
      <AnimatePresence>
        {isExporting && (
          <motion.div 
            initial={{ opacity: 0 }}
            animate={{ opacity: 1 }}
            exit={{ opacity: 0 }}
            className="fixed inset-0 z-[200] bg-black/80 backdrop-blur-md flex flex-col items-center justify-center"
          >
            <div className="w-16 h-16 border-4 border-brand-primary border-t-transparent rounded-full animate-spin mb-6" />
            <p className="text-white font-black text-sm uppercase tracking-widest animate-pulse">
              {isSharingImage ? 'Generando imagen...' : 'Generando documento PDF...'}
            </p>
          </motion.div>
        )}
      </AnimatePresence>
    </div>
  );
};

const SettlementMetric: React.FC<{ value: number; color: string }> = ({ value, color }) => (
    <span className={cn('truncate text-right text-[9px] font-black', color)}>
      {value < 0 ? '−' : ''}${formatCurrency(Math.abs(value))}
    </span>
);
