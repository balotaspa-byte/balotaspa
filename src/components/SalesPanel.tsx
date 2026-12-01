import React, { useState, useMemo, useRef, useEffect } from 'react';
import { useStore, Entry, Ticket } from '../store/useStore';
import { cn, formatAMPM, generateId, getCurrentTimeMinutes, toCents, fromCents, formatCurrency, getDrawStatus, formatPlayNumberForDisplay, getCustomerDisplayName } from '../utils/helpers';
import { Calendar, ChevronDown, Delete, RotateCcw, Plus, Zap, Ticket as TicketIcon, Check } from 'lucide-react';
import { motion, AnimatePresence } from 'motion/react';
import { TicketModal } from './TicketModal';
import { SaleCustomerModal } from './Sales/SaleCustomerModal';
import { QuickPasteModal } from './Sales/QuickPasteModal';
import { softRefresh } from '../utils/softRefresh';
import { PullToRefresh } from './PullToRefresh';
import { buildDrawEntries, getEntriesForDraw } from '../utils/ticketUtils';
import { isChanceSale } from '../utils/saleValidation';
import { useMinuteTick } from '../utils/useMinuteTick';
import { isRegularDraw } from '../utils/drawUtils';

type InputTarget = 'number' | 'amount';

export const SalesPanel: React.FC = () => {
  const {
    draws, 
    addTicket, 
    updateTicket,
    reusedTicket, 
    setReusedTicket, 
    editingTicket,
    editingDrawIds,
    setEditingTicket,
    nextTicketSequence, 
    incrementSequence,
    settings,
    currentUser,
  } = useStore();

  const clockTick = useMinuteTick();
  const activeDraws = useMemo(() => {
    const now = getCurrentTimeMinutes();
    if (now < 5) return [];
    const baseDraws = draws.filter(d => d.isActive && isRegularDraw(d));
    return baseDraws.filter(d => getDrawStatus(d) === 'open');
  }, [draws, clockTick]);

  const mainDraw = editingTicket
    ? activeDraws.find(draw => draw.id === editingDrawIds?.[0])
    : activeDraws.length === 1 ? activeDraws[0] : undefined;
  const [isCustomerModalOpen, setIsCustomerModalOpen] = useState(false);
  const [isQuickPasteOpen, setIsQuickPasteOpen] = useState(false);
  const [isInverted, setIsInverted] = useState(false);

  const [activeInput, setActiveInput] = useState<InputTarget>('number');
  
  const [numberInput, setNumberInput] = useState('');
  const [amountInput, setAmountInput] = useState('1');
  
  const [drawEntryMap, setDrawEntryMap] = useState<Record<string, Entry[]>>({});
  const [editingEntryId, setEditingEntryId] = useState<string | null>(null);
  const [showTicket, setShowTicket] = useState(false);
  const [lastTicket, setLastTicket] = useState<Ticket | null>(null);
  const [prefilledCustomerName, setPrefilledCustomerName] = useState('');
  const [isProcessingSale, setIsProcessingSale] = useState(false);
  const saleSubmissionLockRef = useRef(false);

  // Chance Price state
  const [selectedPriceId, setSelectedPriceId] = useState<string | null>(null);
  const [isPriceSelectorOpen, setIsPriceSelectorOpen] = useState(false);
  const { chancePrices = [] } = settings;

  useEffect(() => {
    if (!selectedPriceId && chancePrices.length > 0) {
        const defaultPrice = chancePrices.find(p => p.isDefault) || chancePrices[0];
        setSelectedPriceId(defaultPrice.id);
    }
  }, [chancePrices, selectedPriceId]);

  const price = chancePrices.find(item => item.id === selectedPriceId) || chancePrices.find(item => item.isDefault) || chancePrices[0];
  const currentPricePerUnit = price?.value ?? settings.pricePerTime;

  const sanitizeEntryForNewSale = (entry: Entry): Entry => ({
    id: generateId(),
    number: entry.number,
    amount: Number(entry.amount),
    pieces: Number(entry.pieces),
    type: entry.type,
    status: 'pending',
    ...(entry.priceId ? { priceId: entry.priceId } : {}),
  });

  const handleQuickPaste = (entries: Entry[]) => {
    if (!mainDraw || !isChanceSale(entries)) {
      alert('Se requiere un sorteo abierto y chances de dos cifras.');
      return;
    }
    setDrawEntryMap(prev => {
      const next = [...(prev[mainDraw.id] || [])];
      for (const entry of entries) {
        const index = next.findIndex(e => e.number === entry.number && e.priceId === entry.priceId);
        if (index < 0) next.push(sanitizeEntryForNewSale(entry));
        else next[index] = { ...next[index], pieces: next[index].pieces + entry.pieces, amount: fromCents(toCents(next[index].amount) + toCents(entry.amount)) };
      }
      return { [mainDraw.id]: next };
    });
    setIsQuickPasteOpen(false);
  };

  useEffect(() => {
    if (!reusedTicket) return;
    setReusedTicket(null);
    if (!mainDraw) {
      alert('Se requiere un único sorteo abierto para reutilizar la jugada.');
      return;
    }
    if (!isChanceSale(reusedTicket.entries)) {
      alert('Solo se pueden reutilizar jugadas de chance de dos cifras.');
      return;
    }
    setDrawEntryMap({ [mainDraw.id]: reusedTicket.entries.map(sanitizeEntryForNewSale) });
  }, [reusedTicket, mainDraw, setReusedTicket]);

  useEffect(() => {
    if (!editingTicket || !editingDrawIds?.length) return;
    const id = editingDrawIds[0];
    setDrawEntryMap({ [id]: getEntriesForDraw(editingTicket, id) });
    setPrefilledCustomerName(editingTicket.customerName);
  }, [editingTicket, editingDrawIds]);

  useEffect(() => {
    if (editingTicket) return;
    const openIds = new Set(activeDraws.map((draw) => draw.id));
    const closedWithPlays = Object.keys(drawEntryMap).filter((drawId) => !openIds.has(drawId) && (drawEntryMap[drawId] || []).length > 0);
    if (closedWithPlays.length === 0) return;
    const names = closedWithPlays.map((drawId) => draws.find((draw) => draw.id === drawId)?.name || 'Sorteo').join(', ');
    setDrawEntryMap((prev) => Object.fromEntries(Object.entries(prev).filter(([drawId]) => !closedWithPlays.includes(drawId))));
    alert(`El sorteo ${names} cerró. Sus jugadas se quitaron de la venta.`);
  }, [activeDraws]);

  const handleKeypadPress = (val: string) => {
    if (!mainDraw || val === '.') return;
    const maxDigits = 2;
    if (activeInput === 'number') {
      if (numberInput.length < maxDigits) {
        const nextVal = numberInput + val;
        setNumberInput(nextVal);
        if (nextVal.length === maxDigits) {
          setTimeout(() => {
            setActiveInput('amount');
            if (amountInput === '1') setAmountInput('');
          }, 100);
        }
      }
    } else {
      setAmountInput((prev) => {
        return prev === '0' || prev === '' ? val : prev + val;
      });
    }
  };

  const handleBackspace = () => {
    if (activeInput === 'number') {
      setNumberInput(prev => prev.slice(0, -1));
    } else {
      setAmountInput(prev => prev.slice(0, -1));
    }
  };

  const handleReset = () => {
    setNumberInput('');
    setAmountInput('1');
    setActiveInput('number');
    setEditingEntryId(null);
  };

  const handleEditEntry = (entry: Entry) => {
    setEditingEntryId(entry.id || null);
    setNumberInput(entry.number);
    setAmountInput(String(entry.pieces));
    if (entry.type === 'CHANCE' && entry.priceId) {
      setSelectedPriceId(entry.priceId);
    }
    setActiveInput('amount');
  };

  const handleRemoveEntryForDraw = (drawId: string, entryId: string) => {
    setDrawEntryMap((prev) => ({
      ...prev,
      [drawId]: (prev[drawId] || []).filter((entry) => entry.id !== entryId),
    }));
    if (editingEntryId === entryId) handleReset();
  };

  const handleAddEntry = () => {
    if (!mainDraw || !/^\d{2}$/.test(numberInput)) return;
    const pieces = Number(amountInput);
    if (!Number.isSafeInteger(pieces) || pieces <= 0) return;
    if (!price) {
      alert('Configura un precio de chance antes de vender.');
      return;
    }
    const entry: Entry = { id: editingEntryId || generateId(), number: numberInput, type: 'CHANCE', pieces,
      priceId: price.id, amount: Number((pieces * price.value).toFixed(2)), status: 'pending' };
    setDrawEntryMap(prev => {
      const entries = [...(prev[mainDraw.id] || [])];
      const index = editingEntryId ? entries.findIndex(e => e.id === editingEntryId)
        : entries.findIndex(e => e.number === entry.number && e.priceId === entry.priceId);
      if (index < 0) entries.push(entry);
      else if (editingEntryId) entries[index] = entry;
      else entries[index] = { ...entries[index], pieces: entries[index].pieces + pieces,
        amount: fromCents(toCents(entries[index].amount) + toCents(entry.amount)) };
      return { [mainDraw.id]: entries };
    });
    handleReset();
  };

  const previewGroups = useMemo(() => {
    return draws.filter(draw => drawEntryMap[draw.id]?.length).map((draw) => {
      const groupEntries = drawEntryMap[draw.id] || [];
      const subtotalCents = groupEntries.reduce((sum, entry) => sum + toCents(entry.amount), 0);
      return {
        drawId: draw.id,
        drawName: draw.name,
        entries: groupEntries,
        subtotal: fromCents(subtotalCents),
      };
    });
  }, [draws, drawEntryMap]);

  const totalAmount = useMemo(
    () => fromCents(previewGroups.reduce((sum, group) => sum + toCents(group.subtotal), 0)),
    [previewGroups]
  );

  const hasEntries = previewGroups.length > 0;
  const totalLinesInCart = previewGroups.reduce((sum, group) => sum + group.entries.length, 0);

  const handleOpenCustomerModal = () => {
    if (!hasEntries) return;
    setIsCustomerModalOpen(true);
  };
  
  const handleCancelPlay = () => {
    setDrawEntryMap({});
    handleReset();
    setEditingEntryId(null);
    setEditingTicket(null);
    setPrefilledCustomerName('');
  };
  
  const handleGenerateTicket = async (customerName: string) => {
    if (isProcessingSale || saleSubmissionLockRef.current) return;

    saleSubmissionLockRef.current = true;
    setIsProcessingSale(true);

    try {
      if (!mainDraw || getDrawStatus(mainDraw) !== 'open' || !isChanceSale(drawEntryMap[mainDraw.id] || [])) {
        alert('Se requiere un sorteo abierto con jugadas de chance.');
        return;
      }
      const validDrawIds = [mainDraw.id];
      const allDrawNames = [mainDraw.name];
      const entries = drawEntryMap[mainDraw.id].map(sanitizeEntryForNewSale);
      const drawEntries = buildDrawEntries(validDrawIds, allDrawNames, { [mainDraw.id]: entries });
      const total = drawEntries[0].subtotal;
      const rate = currentUser?.commission ?? settings.commissionRate;

      if (editingTicket) {
        const updatedTicket: Partial<Ticket> = {
          drawIds: validDrawIds,
          drawNames: allDrawNames,
          drawEntries,
          entries,
          total,
          commission: Number((total * rate).toFixed(2)),
          commissionRateApplied: rate,
          customerName: customerName.trim() || editingTicket.customerName,
        };
        const persistedUpdatedTicket = await updateTicket(editingTicket.id, updatedTicket);
        setLastTicket(persistedUpdatedTicket);
      } else {
        const newTicket: Ticket = {
          id: generateId(),
          drawIds: validDrawIds,
          drawNames: allDrawNames,
          drawEntries,
          entries,
          total,
          commission: Number((total * rate).toFixed(2)),
          commissionRateApplied: rate,
          timestamp: Date.now(),
          customerName: customerName.trim() || getCustomerDisplayName('', nextTicketSequence),
          sequenceNumber: nextTicketSequence,
          sellerName: currentUser?.name || 'Vendedor',
        };
        const finalTicket = await addTicket(newTicket);
        setLastTicket(finalTicket);
        incrementSequence();
      }

      setShowTicket(true);
      setEditingTicket(null);
      setDrawEntryMap({});
      setPrefilledCustomerName('');
      setIsCustomerModalOpen(false);

    } catch (error) {
        console.error('Error al registrar la venta:', error);
        alert('La venta no pudo ser registrada. Por favor, intente de nuevo.');
    } finally {
      saleSubmissionLockRef.current = false;
      setIsProcessingSale(false);
    }
  };

  const selectedPriceName = useMemo(() => {
      return chancePrices.find(p => p.id === selectedPriceId)?.name || 'Precio';
  }, [selectedPriceId, chancePrices]);


  return (
    <div className="flex flex-col h-full bg-dark-bg text-white select-none">
      <PullToRefresh onRefresh={async () => softRefresh()} className="flex-1 px-3 pt-2 pb-4 space-y-2">
        <div className="bg-card-bg rounded-xl px-3 h-10 flex items-center gap-2.5 border border-white/5">
          <Calendar size={16} className="text-brand-strong" />
          <div>
            <p className="text-[9px] font-bold uppercase tracking-wider">Sorteo activo · Chance</p>
            <p className="font-bold text-[13px]">{mainDraw ? `${mainDraw.name} ${formatAMPM(mainDraw.drawTime)}` : activeDraws.length > 1 ? 'Deja un solo sorteo activo en Configuración' : 'Sin sorteo abierto'}</p>
          </div>
        </div>

        {/* Inputs */}
        <div className="grid grid-cols-2 gap-3">
          <button onClick={() => setActiveInput('number')} className={cn("bg-card-bg rounded-2xl h-20 flex flex-col items-center justify-center border-2 transition-all relative overflow-hidden", activeInput === 'number' ? "border-brand-primary bg-brand-primary/10" : "border-transparent")}>
            <p className="text-xs font-bold text-white uppercase tracking-wider mb-1">Número</p>
            <p className="text-3xl font-black tracking-widest leading-none">{numberInput || '--'}</p>
          </button>
          <div className={cn("bg-card-bg rounded-2xl h-20 flex flex-col items-center justify-center border-2 transition-all relative", activeInput === 'amount' ? "border-brand-primary bg-brand-primary/10" : "border-transparent")} onClick={() => { setActiveInput('amount'); if (amountInput === '1') setAmountInput(''); }}>
            <div className="text-xs font-bold text-white uppercase tracking-wider mb-1 flex items-center gap-1.5">
                <span>Piezas</span>
                {chancePrices.length > 1 && (
                  <div className='relative'>
                      <button onClick={(e) => { e.stopPropagation(); setIsPriceSelectorOpen(prev => !prev); }} className='bg-slate-700/50 rounded-md px-1.5 text-slate-300 flex items-center gap-1 text-[10px] font-bold'>
                          {selectedPriceName} <ChevronDown size={12}/>
                      </button>
                      {isPriceSelectorOpen && (
                          <div className='absolute top-full right-0 mt-1 bg-slate-900 border border-slate-700 rounded-lg shadow-lg z-10 p-1 w-24'>
                              {chancePrices.map(p => (
                                  <button key={p.id} onClick={(e) => { e.stopPropagation(); setSelectedPriceId(p.id); setIsPriceSelectorOpen(false); }} className={cn('block w-full text-left px-2 py-1.5 text-xs font-bold rounded-md', selectedPriceId === p.id ? 'bg-white text-violet-950' : 'hover:bg-slate-800 text-slate-300')}>
                                      {p.name}
                                  </button>
                              ))}
                          </div>
                      )}
                  </div>
                )}
            </div>
            <p className="text-3xl font-black leading-none text-center">{amountInput}</p>
            <p className="text-[10px] text-white mt-1 font-bold tracking-tight">Total: ${formatCurrency((parseInt(amountInput, 10) || 0) * currentPricePerUnit)}</p>
          </div>
        </div>

        {/* Keypad, Actions, Cart... */}
        <div className="grid grid-cols-3 gap-3 px-1 mt-2">
          {[1, 2, 3, 4, 5, 6, 7, 8, 9].map(n => (
            <button key={n} onClick={() => handleKeypadPress(n.toString())} className="keypad-button">{n}</button>
          ))}
          <button onClick={() => handleKeypadPress('.')} className="keypad-button">.</button>
          <button onClick={() => handleKeypadPress('0')} className="keypad-button">0</button>
          <button onClick={handleBackspace} className="keypad-button text-brand-primary"><Delete size={24} /></button>
        </div>

        <div className="flex justify-center pt-2 pb-1">
          <button onClick={handleReset} className="text-red-500 active:rotate-[-180deg] transition-transform duration-300"><RotateCcw size={20} /></button>
        </div>

        <div className="space-y-3 pb-2">
          <button onClick={handleAddEntry} disabled={!numberInput || !mainDraw} className="w-full h-14 rounded-2xl bg-yellow-500 text-black font-black text-sm flex items-center justify-center gap-2 transition-all active:scale-[0.98] shadow-lg shadow-yellow-500/20 disabled:opacity-50">
            {editingEntryId ? <Check size={18} strokeWidth={3} /> : <Plus size={18} strokeWidth={3} />}
            {editingEntryId ? 'Guardar Cambios' : 'Agregar al Ticket'}
          </button>

          <AnimatePresence>
            {hasEntries && (
              <motion.div initial={{ opacity: 0, y: 20 }} animate={{ opacity: 1, y: 0 }} className="space-y-2 mt-4">
                <div className="flex items-center justify-between px-1">
                    <span className="text-xs font-black text-white uppercase tracking-widest">Jugadas del Ticket</span>
                    <span className="text-xs font-black text-white uppercase tracking-widest">{totalLinesInCart} Líneas</span>
                </div>
                <div className="space-y-2.5 max-h-[280px] overflow-y-auto no-scrollbar pb-2">
                  {previewGroups.map((group) => (
                    <div key={group.drawId} className="bg-card-bg border border-white/5 rounded-xl p-3 space-y-2.5">
                      <div className="flex items-center justify-between">
                          <span className="text-sm font-bold text-slate-200 uppercase tracking-wide">{group.drawName}</span>
                          <span className="text-sm font-bold text-white">${formatCurrency(group.subtotal)}</span>
                      </div>
                      <div className="flex flex-wrap gap-x-4 gap-y-2">
                        {group.entries.map((entry) => {
                            const priceInfo = entry.type === 'CHANCE' && chancePrices.find(p => p.id === entry.priceId);
                            return (
                                <div key={`${group.drawId}-${entry.id}`} onClick={() => handleEditEntry(entry)} className={cn("min-w-[80px] py-0.5 transition-all active:scale-[0.98] cursor-pointer rounded-lg", editingEntryId === entry.id && "bg-yellow-500/10 px-2")}>
                                    <div className="flex items-baseline gap-1.5">
                                        <p className={cn("text-base font-bold text-white leading-none tracking-wider", editingEntryId === entry.id && "text-yellow-400")}>{formatPlayNumberForDisplay(entry.number, entry.type)}</p>
                                        <button onClick={(e) => { e.stopPropagation(); handleRemoveEntryForDraw(group.drawId, entry.id!); }} className="text-slate-600 hover:text-red-400 transition-colors"><Delete size={10} /></button>
                                    </div>
                                    <p className="text-xs text-white leading-none mt-1">
                                        x{entry.pieces} {priceInfo && <span className='text-white text-[9px]'>({priceInfo.name})</span>} <span className="text-white font-semibold">${formatCurrency(entry.amount)}</span>
                                    </p>
                                </div>
                            );
                        })}
                      </div>
                    </div>
                  ))}
                </div>
              </motion.div>
            )}
          </AnimatePresence>

          <div className="flex items-center gap-3">
            <button disabled={!mainDraw} onClick={() => setIsQuickPasteOpen(true)} className="w-full h-12 rounded-xl bg-card-bg border border-white/5 font-black text-xs text-white flex items-center justify-center gap-2 active:bg-slate-800 uppercase tracking-wider">
              <Zap size={14} className="text-brand-glow" /> Pegado Rápido
            </button>
            {hasEntries && <button onClick={handleCancelPlay} className="w-full h-12 rounded-xl bg-red-500/10 border border-red-400/25 text-red-300 font-black text-xs uppercase tracking-widest active:scale-[0.98] transition-all">Cancelar Venta</button>}
          </div>

          {hasEntries && (
            <motion.div initial={{ opacity: 0, y: 12 }} animate={{ opacity: 1, y: 0 }} className="mt-2 rounded-2xl bg-brand-primary p-3 shadow-xl shadow-brand-primary/20 flex items-center justify-between gap-3">
              <div className="flex items-center gap-2.5 min-w-0">
                <div className="shrink-0 rounded-lg bg-black/15 p-2">
                  <TicketIcon size={18} className="text-white" />
                </div>
                <div className="min-w-0">
                  <p className="text-[10px] font-bold text-black/70 uppercase tracking-wider">Total a pagar</p>
                  <p className="text-lg font-black text-white leading-tight">${formatCurrency(totalAmount)}</p>
                </div>
              </div>
              <div className="flex shrink-0 items-center gap-2">
                {editingTicket && <button onClick={handleCancelPlay} className="h-10 rounded-lg bg-black/15 px-3 text-[10px] font-black text-white active:scale-95">Cancelar</button>}
                <button onClick={handleOpenCustomerModal} disabled={!mainDraw || isProcessingSale} className="h-10 rounded-lg bg-white px-4 text-sm font-black text-violet-950 shadow-md active:scale-95 disabled:opacity-50">
                  {isProcessingSale ? 'Procesando...' : editingTicket ? 'Actualizar' : 'Vender'}
                </button>
              </div>
            </motion.div>
          )}
        </div>
      </PullToRefresh>
      
      <QuickPasteModal isOpen={isQuickPasteOpen} onClose={() => setIsQuickPasteOpen(false)} onConfirm={handleQuickPaste} gameMode="CHANCE" requiredDigits={2} chancePrice={price} isInverted={isInverted} setIsInverted={setIsInverted} />
      <SaleCustomerModal isOpen={isCustomerModalOpen} onClose={() => setIsCustomerModalOpen(false)} onConfirm={handleGenerateTicket} isSubmitting={isProcessingSale} initialName={prefilledCustomerName} previewGroups={previewGroups} totalAmount={totalAmount} isEditing={!!editingTicket} />
      {showTicket && lastTicket && <TicketModal ticket={lastTicket} onClose={() => setShowTicket(false)} saleConfirmation />}
    </div>
  );
};
