import React, { useState, useMemo } from 'react';
import { Calendar, Check, ChevronDown, Lock, BarChart3, Share2, LayoutGrid, List } from 'lucide-react';
import { Capacitor } from '@capacitor/core';
import { Share } from '@capacitor/share';
import { doc, updateDoc } from 'firebase/firestore';
import { db } from '../../firebase';
import { cn, formatAMPM, formatCurrency, formatPlayNumberForDisplay, getBusinessDate, getDrawStatus, getPlayTypeAbbreviation, normalizeUserRole } from '../../utils/helpers';
import { Ticket, Entry, Draw, useStore } from '../../store/useStore';
import { calculateTicketPayoutForDraw, calculateTicketSalesForDraw, getEntriesForDraw } from '../../utils/ticketUtils';
import { motion, AnimatePresence } from 'motion/react';
import { StatsResultsHeader } from './StatsResultsHeader';
import { StatsNumberGrid } from './StatsNumberGrid';
import { StatsCombinationsSection } from './StatsCombinationsSection';
import { TicketsForNumberModal } from '../Sales/TicketsForNumberModal';
import { getResultDigitsForPlay, hasCompleteDrawResults } from '../../utils/drawUtils';
import { createBestSellingImage, createBestSellingPdf, shareReportPdf } from '../../utils/shareReportPdf';
import { shareGeneratedImage } from '../../utils/shareGeneratedImage';
import { calculateExcess, formatExcessText } from '../../utils/excess';

interface DrawStatsProps {
  draw: Draw;
  tickets: Ticket[];
  reportScope?: 'local' | 'global';
}

type ReportFilter = 'global' | 'chance' | 'billete' | 'pale' | 'excess';

const reportFilterOptions: Array<{ id: ReportFilter; label: string }> = [
  { id: 'global', label: 'Global' },
  { id: 'chance', label: 'Chances' },
  { id: 'excess', label: 'Excedentes' },
  { id: 'billete', label: 'Billetes' },
  { id: 'pale', label: 'Palés' },
];

export const StatsDrawCard: React.FC<DrawStatsProps> = ({ draw, tickets, reportScope = 'local' }) => {
  const [isExpanded, setIsExpanded] = useState(false);
  const [selectedCombination, setSelectedCombination] = useState<Entry | null>(null);
  const [viewMode, setViewMode] = useState<'grid' | 'list'>('grid');
  const [selectedReportFilter, setReportFilter] = useState<ReportFilter>('global');
  const [selectedNumber, setSelectedNumber] = useState<string | null>(null);
  const [isSharing, setIsSharing] = useState(false);
  const [isRegisteringExcess, setIsRegisteringExcess] = useState(false);
  const [excessNotice, setExcessNotice] = useState('');

  const { settings, currentUser } = useStore();
  const canViewExcess = normalizeUserRole(currentUser?.role) === 'CEO';
  const reportFilter = selectedReportFilter === 'excess' && !canViewExcess ? 'global' : selectedReportFilter;
  const canShareReport = ['CEO', 'USUARIO'].includes(currentUser?.role || '');
  const stats = useMemo(() => {
    const drawTickets = tickets.filter(t => t.drawIds?.includes(draw.id));
    
    const pricePerTime = settings.pricePerTime || 1;

    const totalSoldMoney = drawTickets.reduce((sum, t) => sum + calculateTicketSalesForDraw(t, draw.id), 0);
    const totalChancePieces = drawTickets.reduce((sum, ticket) => (
      sum + getEntriesForDraw(ticket, draw.id).reduce((entrySum, entry) => entrySum + (entry.type === 'CHANCE' ? entry.pieces : 0), 0)
    ), 0);
    const totalFractions = totalChancePieces;

    let totalPrizes = 0;
    if (hasCompleteDrawResults(draw)) {
      drawTickets.forEach(t => {
        totalPrizes += calculateTicketPayoutForDraw(t, draw, settings);
      });
    }

    const salesByNumber: { [number: string]: number } = {};
    const prizesByNumber: { [number: string]: number } = {};
    const combinationsMap: { [key: string]: Entry } = {};
    const salesByType: Record<'CHANCE' | 'BILLETE' | 'PALÉ', number> = {
      CHANCE: 0,
      BILLETE: 0,
      'PALÉ': 0,
    };
    
    drawTickets.forEach(t => {
      getEntriesForDraw(t, draw.id).forEach(e => {
        const amountForDraw = e.amount;
        const pieces = e.pieces;
        
        if (e.type === 'CHANCE') {
          salesByType.CHANCE += amountForDraw;
          const num = e.number.length === 4 ? e.number.slice(-2) : e.number;
          salesByNumber[num] = (salesByNumber[num] || 0) + pieces;
          if (e.prize && e.prize > 0) {
            prizesByNumber[num] = (prizesByNumber[num] || 0) + e.prize;
          }
        } else if (e.type === 'PALÉ') {
          salesByType['PALÉ'] += amountForDraw;
          const key = `${e.type}-${e.number}`;
          if (combinationsMap[key]) {
            combinationsMap[key].amount = Number((combinationsMap[key].amount + amountForDraw).toFixed(2));
            (combinationsMap[key] as any).quantity = ((combinationsMap[key] as any).quantity || 0) + pieces;
            if (e.prize) {
              combinationsMap[key].prize = (combinationsMap[key].prize || 0) + e.prize;
            }
          } else {
            combinationsMap[key] = { ...e, amount: amountForDraw };
            (combinationsMap[key] as any).quantity = pieces;
          }
        } else if (e.type === 'BILLETE' || e.type === 'BILLETE_ESPECIAL') {
          salesByType.BILLETE += amountForDraw;
          const key = `${e.type}-${e.number}`;
          if (combinationsMap[key]) {
            combinationsMap[key].amount = Number((combinationsMap[key].amount + amountForDraw).toFixed(2));
            (combinationsMap[key] as any).quantity = ((combinationsMap[key] as any).quantity || 0) + pieces;
            if (e.prize) {
              combinationsMap[key].prize = (combinationsMap[key].prize || 0) + e.prize;
            }
          } else {
            combinationsMap[key] = { ...e, amount: amountForDraw };
            (combinationsMap[key] as any).quantity = pieces;
          }
        }
      });
    });

    const combinations = Object.values(combinationsMap).sort((a, b) => {
      const aGroup = a.type === 'PALÉ' ? 0 : 1;
      const bGroup = b.type === 'PALÉ' ? 0 : 1;
      return aGroup - bGroup || b.amount - a.amount;
    });
    const chanceRows = Object.entries(salesByNumber)
      .map(([number, pieces]) => ({ number, pieces }))
      .sort((a, b) => b.pieces - a.pieces || a.number.localeCompare(b.number));
    const hasResults = hasCompleteDrawResults(draw);
    const isLoss = totalPrizes > totalSoldMoney;
    const isWinnerDraw = hasResults && totalPrizes > 0 && !isLoss;

    return {
      totalSoldMoney,
      totalFractions,
      totalPrizes,
      salesByType,
      salesByNumber,
      prizesByNumber,
      combinations,
      chanceRows,
      isLoss,
      isWinnerDraw
    };
  }, [draw, tickets, settings]);

  const isExcess = reportFilter === 'excess';
  const showsChances = reportFilter === 'global' || reportFilter === 'chance' || isExcess;
  const visibleChanceGrid = isExcess
    ? calculateExcess(stats.salesByNumber, draw.excessThreshold, draw.excessBaseline?.[reportScope])
    : stats.salesByNumber;
  const visibleChanceRows = isExcess
    ? Object.entries(visibleChanceGrid).map(([number, pieces]) => ({ number, pieces })).sort((a, b) => b.pieces - a.pieces || a.number.localeCompare(b.number))
    : showsChances ? stats.chanceRows : [];
  const visibleCombinations = reportFilter === 'global'
    ? stats.combinations
    : reportFilter === 'pale'
      ? stats.combinations.filter((combination) => combination.type === 'PALÉ')
      : reportFilter === 'billete'
        ? stats.combinations.filter((combination) => combination.type === 'BILLETE' || combination.type === 'BILLETE_ESPECIAL')
        : [];
  const filteredTotalSold = reportFilter === 'global'
    ? stats.totalSoldMoney
    : stats.salesByType[reportFilter === 'chance' || isExcess ? 'CHANCE' : reportFilter === 'billete' ? 'BILLETE' : 'PALÉ'];

  const handleShareReport = async (format: 'image' | 'pdf') => {
    if (!canShareReport) return;
    setIsSharing(true);
    try {
      const date = getBusinessDate();
      const formatPieces = (value: number) => (Number.isInteger(value) ? String(value) : value.toFixed(2));
      const selectedFilterLabel = reportFilterOptions.find((option) => option.id === reportFilter)?.label ?? 'Global';
      const reportData = {
        drawName: draw.name,
        drawTime: formatAMPM(draw.drawTime),
        date,
        totalSold: `$${formatCurrency(filteredTotalSold)}`,
        category: selectedFilterLabel,
        isExcess,
        chances: visibleChanceRows
          .filter((row) => isExcess || row.pieces >= 8)
          .map((row) => ({ label: row.number, detail: `${formatPieces(row.pieces)} pz` })),
        chancesGrid: showsChances ? visibleChanceGrid : undefined,
        combinations: visibleCombinations.map((combo) => ({
          label: `${formatPlayNumberForDisplay(combo.number, combo.type)} ${getPlayTypeAbbreviation(combo.type)}`,
          detail: `$${formatCurrency(combo.amount)}`,
        })),
      };
      const drawTimeLabel = formatAMPM(draw.drawTime);
      const title = `Reporte de Ventas ${selectedFilterLabel} - ${drawTimeLabel} ${draw.name}`;
      const reportHeading = reportScope === 'global'
        ? `Reporte de ${drawTimeLabel} ${draw.name} más vendidos globales`
        : `Reporte de ${drawTimeLabel} ${draw.name} más vendidos locales`;
      const text = isExcess
        ? formatExcessText(draw.name, drawTimeLabel, visibleChanceRows)
        : `${reportHeading}\nFiltro: ${selectedFilterLabel}\nFecha: ${date}\nTotal vendido: $${formatCurrency(filteredTotalSold)}`;
      const safeName = `${drawTimeLabel} ${draw.name}`
        .normalize('NFD')
        .replace(/[\u0300-\u036f]/g, '')
        .replace(/[^a-zA-Z0-9]+/g, '-')
        .replace(/^-+|-+$/g, '');

      if (format === 'image') {
        const dataUrl = await createBestSellingImage(reportData);
        await shareGeneratedImage({
          dataUrl,
          fileName: `Reporte-de-Ventas-${safeName}-${date}.png`,
          title,
          text,
          dialogTitle: 'Compartir reporte como imagen',
        });
      } else {
        const bytes = await createBestSellingPdf(reportData);
        await shareReportPdf(bytes, `Reporte-de-Ventas-${safeName}-${date}.pdf`, title, text, 'Compartir reporte como PDF');
      }
    } catch (error) {
      console.error('Error al compartir el reporte de ventas:', error);
      alert('No se pudo generar o compartir el reporte.');
    } finally {
      setIsSharing(false);
    }
  };

  const handleShareExcessText = async () => {
    const text = formatExcessText(draw.name, formatAMPM(draw.drawTime), visibleChanceRows);
    try {
      if (Capacitor.isNativePlatform()) {
        await Share.share({ text, dialogTitle: 'Compartir excedentes' });
      } else if (navigator.share) {
        await navigator.share({ text });
      } else {
        await navigator.clipboard.writeText(text);
        alert('Texto de excedentes copiado.');
      }
    } catch (error) {
      if (error instanceof Error && error.name === 'AbortError') return;
      console.error('Error al compartir los excedentes:', error);
      alert('No se pudo compartir el texto de excedentes.');
    }
  };

  const handleRegisterExcessBaseline = async () => {
    if (!canViewExcess || isRegisteringExcess) return;
    setIsRegisteringExcess(true);
    setExcessNotice('');
    const excessCounts = Object.fromEntries(
      Object.entries(stats.salesByNumber).map(([number, pieces]) => [number, Number(pieces.toFixed(2))]),
    );
    const excessBaseline = { ...draw.excessBaseline, [reportScope]: excessCounts };
    try {
      await updateDoc(doc(db, 'draws', draw.id), { excessBaseline });
      setExcessNotice('Conteo reiniciado desde el valor actual.');
    } catch (error) {
      console.error('Error al registrar el corte de excedentes:', error);
      setExcessNotice('No se pudo registrar el corte.');
    } finally {
      setIsRegisteringExcess(false);
    }
  };

  return (
    <div className={cn(
      "rounded-[1.2rem] border transition-all duration-300 overflow-hidden mb-3",
      stats.isLoss
        ? "bg-red-700 border-red-400"
        : stats.isWinnerDraw
          ? "bg-[#0E1B14] border-green-500/30"
          : "bg-[#25173f] border-[#33254a]",
      isExpanded && !stats.isLoss && !stats.isWinnerDraw ? "border-brand-primary/30 shadow-[0_0_20px_rgba(22,163,74,0.1)]" : "",
      isExpanded && stats.isWinnerDraw ? "border-green-500/50 shadow-[0_0_20px_rgba(34,197,94,0.15)]" : "",
      isExpanded && stats.isLoss ? "border-red-300 shadow-[0_0_20px_rgba(220,38,38,0.3)]" : ""
    )}>
      <div 
        onClick={() => setIsExpanded(!isExpanded)}
        className={cn(
          "p-3 flex items-center justify-between transition-colors cursor-pointer",
          stats.isLoss ? "active:bg-red-800" : stats.isWinnerDraw ? "active:bg-green-500/10" : "active:bg-white/5"
        )}
      >
        <div className="flex min-w-0 flex-1 items-center gap-1">
          <motion.div
            animate={{ rotate: isExpanded ? 180 : 0 }}
            className={stats.isLoss ? "text-white" : stats.isWinnerDraw ? "text-green-400" : "text-slate-500"}
          >
            <ChevronDown size={18} />
          </motion.div>
          
          <div className="min-w-0">
            <div className="flex items-center gap-2">
              <h4 className={cn("font-black text-sm tracking-tight leading-none truncate", stats.isLoss ? "text-red-100" : stats.isWinnerDraw ? "text-green-100" : "text-white")}>{draw.name}</h4>
              {getDrawStatus(draw) === 'closed' && <Lock size={10} className={cn("shrink-0", stats.isLoss ? "text-white" : stats.isWinnerDraw ? "text-green-500/60" : "text-slate-600")} />}
              <p className={cn(
                "shrink-0 text-[10px] font-bold uppercase tracking-widest leading-none",
                stats.isLoss ? "text-white" : stats.isWinnerDraw ? "text-green-400/70" : "text-slate-500"
              )}>
                {formatAMPM(draw.drawTime)}
              </p>
            </div>
          </div>
        </div>

        <div className={cn(
          "px-4 py-2 rounded-xl border shadow-inner text-center min-w-[80px]",
          stats.isLoss ? "bg-red-900 border-red-300" : stats.isWinnerDraw ? "bg-green-500/10 border-green-500/20" : "bg-[#170d2c] border-white/5"
        )}>
          <span className={cn(
            "text-[8px] font-black uppercase tracking-widest block mb-0.5",
            stats.isLoss ? "text-white" : stats.isWinnerDraw ? "text-green-400" : "text-slate-500"
          )}>FRACCIONES</span>
          <p className={cn("text-sm font-black leading-none tracking-tight", stats.isLoss ? "text-red-100" : stats.isWinnerDraw ? "text-green-100" : "text-white")}>
            {Number.isInteger(stats.totalFractions) ? stats.totalFractions : stats.totalFractions.toFixed(2)}
          </p>
        </div>
      </div>

      <AnimatePresence>
        {isExpanded && (
          <motion.div
            initial={{ height: 0, opacity: 0 }}
            animate={{ height: 'auto', opacity: 1 }}
            exit={{ height: 0, opacity: 0 }}
            transition={{ duration: 0.3, ease: 'easeInOut' }}
          >
            <div className={cn(
              "px-3 pb-6",
              stats.isLoss ? "bg-red-800" : stats.isWinnerDraw ? "bg-green-950/20" : "bg-black/20"
            )}>
              <div className="h-[1px] w-full bg-white/5 mb-4" />
              
              <StatsResultsHeader results={draw.results} />

              <div className="mb-2 flex items-center justify-between gap-2">
                <div className="flex rounded-lg border border-white/10 bg-black/20 p-0.5">
                  {([['grid', 'Cuadrícula', LayoutGrid], ['list', 'Lista', List]] as const).map(([mode, label, Icon]) => (
                    <button
                      key={mode}
                      type="button"
                      onClick={() => setViewMode(mode)}
                      className={cn(
                        'flex h-7 items-center gap-1 rounded-md px-2.5 text-[10px] font-black uppercase tracking-wide transition-colors',
                        viewMode === mode ? 'bg-white text-violet-950' : 'text-slate-300'
                      )}
                    >
                      <Icon size={12} />
                      {label}
                    </button>
                  ))}
                </div>
                {canShareReport && (
                  <div className="flex items-center gap-1.5">
                    {isExcess && (
                      <button
                        type="button"
                        onClick={handleShareExcessText}
                        disabled={visibleChanceRows.length === 0}
                        className="flex h-7 items-center gap-1 rounded-md border border-white/10 bg-white/5 px-2 text-[9px] font-black uppercase tracking-wide text-white active:scale-95 disabled:opacity-50"
                      >
                        <Share2 size={12} /> Texto
                      </button>
                    )}
                    <button
                      type="button"
                      onClick={() => handleShareReport('image')}
                      disabled={isSharing || (visibleChanceRows.length === 0 && visibleCombinations.length === 0)}
                      className="flex h-7 items-center gap-1 rounded-md border border-brand-primary/30 bg-brand-primary/15 px-2 text-[9px] font-black uppercase tracking-wide text-white active:scale-95 disabled:opacity-50"
                    >
                      <Share2 size={12} />
                      Imagen
                    </button>
                    <button
                      type="button"
                      onClick={() => handleShareReport('pdf')}
                      disabled={isSharing || (visibleChanceRows.length === 0 && visibleCombinations.length === 0)}
                      className="flex h-7 items-center gap-1 rounded-md border border-white/10 bg-white/5 px-2 text-[9px] font-black uppercase tracking-wide text-white active:scale-95 disabled:opacity-50"
                    >
                      <Share2 size={12} />
                      PDF
                    </button>
                  </div>
                )}
              </div>

              <div className="mb-3 flex gap-1 overflow-x-auto rounded-lg border border-white/10 bg-black/20 p-0.5">
                {reportFilterOptions.filter((option) => option.id !== 'excess' || canViewExcess).map((option) => (
                  <button
                    key={option.id}
                    type="button"
                    onClick={() => setReportFilter(option.id)}
                    aria-pressed={reportFilter === option.id}
                    className={cn(
                      'h-7 flex-1 whitespace-nowrap rounded-md px-2 text-[9px] font-black uppercase tracking-wide transition-colors',
                      reportFilter === option.id ? 'bg-white text-violet-950' : 'text-slate-300'
                    )}
                  >
                    {option.label}
                  </button>
                ))}
              </div>

              {isExcess && canViewExcess && (
                <div className="mb-3 flex items-center justify-between gap-3">
                  {excessNotice && <p role="status" className="text-[10px] font-bold text-slate-400">{excessNotice}</p>}
                  <button
                    type="button"
                    onClick={handleRegisterExcessBaseline}
                    disabled={isRegisteringExcess}
                    className="ml-auto flex h-8 shrink-0 items-center gap-1.5 rounded-md border border-emerald-400/30 bg-emerald-500/10 px-2.5 text-[9px] font-black uppercase tracking-wide text-emerald-300 disabled:opacity-50"
                  >
                    <Check size={13} /> {isRegisteringExcess ? 'Registrando…' : 'Registrar corte'}
                  </button>
                </div>
              )}

              {viewMode === 'list' ? (
                <div className="space-y-1">
                  {visibleChanceRows.length === 0 && visibleCombinations.length === 0 && (
                    <p className="py-4 text-center text-[10px] font-bold uppercase text-slate-500">{isExcess ? 'Sin excedentes' : 'Sin ventas'}</p>
                  )}
                  {visibleChanceRows.map((row, index) => (
                    <button
                      type="button"
                      key={row.number}
                      onClick={() => setSelectedNumber(row.number)}
                      className="flex w-full items-center justify-between rounded-lg border border-white/5 bg-white/5 px-3 py-1.5 text-left active:bg-white/10"
                    >
                      <span className="text-[10px] font-bold text-slate-500">{index + 1}</span>
                      <span className="flex-1 pl-3 text-sm font-black text-white">{row.number}</span>
                      <span className="text-xs font-black text-white">
                        {Number.isInteger(row.pieces) ? row.pieces : row.pieces.toFixed(2)} pz
                      </span>
                    </button>
                  ))}
                  <StatsCombinationsSection combinations={visibleCombinations} onSelect={setSelectedCombination} />
                </div>
              ) : (
              <>
              {showsChances && (
                <>
                  <StatsNumberGrid
                    drawId={draw.id}
                    salesByNumber={visibleChanceGrid}
                    results={isExcess ? undefined : draw.results?.map((result, index) => getResultDigitsForPlay(draw, result, 2, 'chance', index))}
                  />

                  <div className="flex flex-wrap items-center justify-center gap-x-4 gap-y-2 mt-4 px-1">
                    <div className="flex items-center gap-1.5">
                      <div className="w-3 h-3 rounded-sm border border-white/15 bg-white/10" />
                      <span className="text-[9px] font-bold uppercase tracking-wide text-slate-200">{isExcess ? 'Sin excedente' : 'Sin ventas'}</span>
                    </div>
                    <div className="flex items-center gap-1.5">
                      <div className="w-3 h-3 rounded-sm border border-emerald-300/30" style={{ backgroundColor: 'rgba(22, 163, 74, 0.35)' }} />
                      <span className="text-[9px] font-bold uppercase tracking-wide text-slate-200">{isExcess ? 'Excedente bajo' : 'Venta baja'}</span>
                    </div>
                    <div className="flex items-center gap-1.5">
                      <div className="w-3 h-3 rounded-sm border border-emerald-200/50" style={{ backgroundColor: 'rgba(22, 163, 74, 0.9)' }} />
                      <span className="text-[9px] font-bold uppercase tracking-wide text-slate-200">{isExcess ? 'Excedente alto' : 'Venta alta'}</span>
                    </div>
                  </div>
                </>
              )}
              {visibleChanceRows.length === 0 && visibleCombinations.length === 0 && (
                <p className="py-4 text-center text-[10px] font-bold uppercase text-slate-500">Sin ventas</p>
              )}
              <StatsCombinationsSection combinations={visibleCombinations} onSelect={setSelectedCombination} />
              </>
              )}
            </div>
          </motion.div>
        )}
      </AnimatePresence>

      {selectedNumber && (
        <TicketsForNumberModal
          drawId={draw.id}
          number={selectedNumber}
          onClose={() => setSelectedNumber(null)}
        />
      )}

      {selectedCombination && (
        <TicketsForNumberModal
          drawId={draw.id}
          number={selectedCombination.number}
          entryType={selectedCombination.type}
          onClose={() => setSelectedCombination(null)}
        />
      )}
    </div>
  );
};
