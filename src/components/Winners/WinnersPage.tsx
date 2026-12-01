import React, { Suspense, useMemo, useState } from 'react';
import { useStore, Ticket } from '../../store/useStore';
import { Trophy, Clock, User, ChevronRight, Search, Ticket as TicketIcon, ScanLine } from 'lucide-react';
import { formatCurrency, getBusinessDate, getCustomerDisplayName, sortDrawsByTime } from '../../utils/helpers';
import { motion, AnimatePresence } from 'motion/react';
import { TicketModal } from '../TicketModal';
import { calculateTicketPayoutForDraw, getEntriesForDraw, getTicketSubtotalForDraw, getWinningEntriesForDraw, normalizeTicketDrawEntries } from '../../utils/ticketUtils';
import { hasCompleteDrawResults } from '../../utils/drawUtils';
import { collection, doc, getDocFromServer, getDocsFromServer, query, where } from 'firebase/firestore';
import { db } from '../../firebase';
import { getTicketIdFromQr, resolveScannedTicket, type ScannedTicket } from '../../utils/scannedTicket';

const TicketQrScanner = React.lazy(() => import('./TicketQrScanner'));

export const WinnersPage: React.FC = () => {
  const { tickets, draws, currentUser } = useStore();
  const [searchTerm, setSearchTerm] = useState('');
  const [selectedTicket, setSelectedTicket] = useState<ScannedTicket | null>(null);
  const [isQrScannerOpen, setIsQrScannerOpen] = useState(false);

  const handleTicketQr = async (rawValue: string) => {
    const ticketId = getTicketIdFromQr(rawValue, window.location.origin);
    if (!ticketId) throw new Error('El código QR no contiene un identificador de ticket válido.');
    if (!currentUser) throw new Error('Inicia sesión para consultar el ticket.');

    let liveSnapshot;
    let archiveSnapshot;
    try {
      const archiveCollection = collection(db, 'archiveRecords');
      const archiveQuery = currentUser.role === 'CEO'
        ? query(archiveCollection, where('ticketId', '==', ticketId))
        : query(archiveCollection, where('ticketId', '==', ticketId), where('userId', '==', currentUser.id));
      [liveSnapshot, archiveSnapshot] = await Promise.all([
        getDocFromServer(doc(db, 'tickets', ticketId)),
        getDocsFromServer(archiveQuery),
      ]);
    } catch (error) {
      console.error('Error al consultar el ticket escaneado:', error);
      const code = (error as { code?: string })?.code;
      if (code === 'permission-denied') {
        throw new Error('No tienes permiso para consultar este ticket.');
      }
      throw new Error('No se pudo validar el ticket. Comprueba tu conexión e intenta de nuevo.');
    }
    const live = liveSnapshot.exists() ? { id: liveSnapshot.id, data: liveSnapshot.data() } : null;
    const archives = archiveSnapshot.docs.map((snapshot) => ({ id: snapshot.id, data: snapshot.data() }));
    if (live && currentUser.role !== 'CEO' && live.data.userId !== currentUser.id) {
      throw new Error('No tienes permiso para consultar este ticket.');
    }
    setSelectedTicket(resolveScannedTicket(ticketId, live, archives, getBusinessDate()));
  };

  // Filter and group winning tickets by draw
  const winnersByDraw = useMemo(() => {
    const winningTickets = tickets.filter(t => (t.totalPrize || 0) > 0);
    
    // Filter by search term (customer name or ticket ID)
    const filtered = winningTickets.filter(t => 
      getCustomerDisplayName(t.customerName, t.sequenceNumber, t.id).toLowerCase().includes(searchTerm.toLowerCase()) ||
      t.id.toLowerCase().includes(searchTerm.toLowerCase())
    );

    const grouped: Record<string, { drawName: string, tickets: Ticket[], totalDrawPrizes: number }> = {};

    filtered.forEach(ticket => {
      ticket.drawIds?.forEach((drawId, idx) => {
        const draw = draws.find(d => d.id === drawId);
        if (!draw || !hasCompleteDrawResults(draw)) return;

        const settings = useStore.getState().settings;
        const drawPrize = calculateTicketPayoutForDraw(ticket, draw, settings);

        if (drawPrize <= 0) return;
        
        if (!grouped[drawId]) {
          grouped[drawId] = {
            drawName: ticket.drawNames[idx] || draw.name,
            tickets: [],
            totalDrawPrizes: 0
          };
        }
        
        // Add ticket to this draw group with its specific prize for this draw
        // We clone the ticket to store the draw-specific prize for display
        const matchingGroup = normalizeTicketDrawEntries(ticket).filter((group) => group.drawId === drawId);
        const winningEntries = getWinningEntriesForDraw(ticket, draw, settings);
        const ticketForDraw = {
          ...ticket,
          drawIds: [drawId],
          drawNames: [ticket.drawNames[idx] || draw.name],
          drawEntries: matchingGroup,
          entries: winningEntries.length > 0 ? winningEntries : getEntriesForDraw(ticket, drawId),
          total: getTicketSubtotalForDraw(ticket, drawId),
          totalPrize: drawPrize,
        };
        grouped[drawId].tickets.push(ticketForDraw);
        grouped[drawId].totalDrawPrizes += drawPrize;
      });
    });

    const orderedDraws = sortDrawsByTime(
      Object.keys(grouped)
        .map((drawId) => draws.find((draw) => draw.id === drawId))
        .filter((draw): draw is NonNullable<typeof draw> => !!draw)
    );
    return orderedDraws.map((draw) => [draw.id, grouped[draw.id]] as const);
  }, [tickets, draws, searchTerm]);

  const totalWinnersCount = useMemo(() => {
    return tickets.filter(t => (t.totalPrize || 0) > 0).length;
  }, [tickets]);

  const totalPrizesAmount = useMemo(() => {
    return tickets.reduce((sum, t) => sum + (t.totalPrize || 0), 0);
  }, [tickets]);

  return (
    <div className="flex flex-col h-full bg-[#170d2c] text-white select-none overflow-hidden">
      <div className="flex-1 overflow-y-auto px-3 py-4 pb-24">
        {/* Summary Header */}
        <div className="grid grid-cols-2 gap-2 mb-4">
          <div className="bg-brand-primary/10 p-3 rounded-2xl border border-brand-primary/20 shadow-lg">
            <div className="flex items-center gap-2 mb-1">
              <Trophy size={12} className="text-brand-primary" />
              <span className="text-[7px] font-black text-white uppercase tracking-widest">Ganadores</span>
            </div>
            <p className="text-xl font-black text-white tracking-tight">{totalWinnersCount}</p>
          </div>
          <div className="bg-emerald-500/10 p-3 rounded-2xl border border-emerald-500/20 shadow-lg">
            <div className="flex items-center gap-2 mb-1">
              <Trophy size={12} className="text-emerald-400" />
              <span className="text-[7px] font-black text-emerald-400 uppercase tracking-widest">Premios</span>
            </div>
            <p className="text-xl font-black text-white tracking-tight">${formatCurrency(totalPrizesAmount)}</p>
          </div>
        </div>

        {/* Search and ticket scan */}
        <div className="mb-4 flex gap-2">
          <div className="relative min-w-0 flex-1">
            <Search className="absolute left-3 top-1/2 -translate-y-1/2 text-slate-500" size={16} />
            <input
              type="text"
              placeholder="Buscar cliente o ticket..."
              value={searchTerm}
              onChange={(e) => setSearchTerm(e.target.value)}
              className="w-full bg-white/5 border border-white/10 rounded-xl py-3 pl-10 pr-3 text-xs font-bold placeholder:text-slate-600 focus:outline-none focus:border-brand-primary/50 transition-all"
            />
          </div>
          <button
            type="button"
            onClick={() => setIsQrScannerOpen(true)}
            title="Escanear QR de ticket"
            className="flex shrink-0 items-center gap-2 rounded-xl border border-brand-primary/30 bg-brand-primary/10 px-3 text-xs font-black uppercase text-white active:scale-95"
          >
            <ScanLine size={16} />
            <span>Escanear</span>
          </button>
        </div>

        {/* Winners List */}
        <div className="space-y-8">
          {winnersByDraw.length > 0 ? (
            winnersByDraw.map(([drawId, data]) => (
              <div key={drawId} className="space-y-4">
                <div className="flex items-center justify-between px-2">
                  <div className="flex items-center gap-2">
                    <div className="w-2 h-2 rounded-full bg-brand-primary" />
                    <h3 className="text-[10px] font-black text-slate-400 uppercase tracking-[0.2em]">{data.drawName}</h3>
                  </div>
                  <span className="text-[10px] font-black text-emerald-400 uppercase tracking-widest">
                    ${formatCurrency(data.totalDrawPrizes)} en premios
                  </span>
                </div>

                <div className="space-y-2">
                  {data.tickets.map((ticket) => (
                    <motion.button
                      key={ticket.id}
                      whileTap={{ scale: 0.98 }}
                      onClick={() => setSelectedTicket({ ticket })}
                      className="w-full bg-[#25173f] p-3 rounded-xl border border-white/5 flex items-center justify-between group hover:bg-white/10 transition-all"
                    >
                      <div className="flex items-center gap-3">
                        <div className="w-10 h-10 bg-brand-primary/10 rounded-lg flex items-center justify-center text-brand-primary group-hover:bg-brand-primary/20 transition-all">
                          <TicketIcon size={20} />
                        </div>
                        <div className="text-left">
                          <div className="flex items-center gap-1.5">
                            <span className="text-[11px] font-black text-white uppercase tracking-tight">#{ticket.sequenceNumber}</span>
                            <span className="text-[9px] font-bold text-slate-500">ID: {ticket.id.substring(0, 8)}</span>
                            <span className="text-[9px] font-bold text-white uppercase">V: {ticket.sellerId ?? '---'}</span>
                          </div>
                          <div className="flex items-center gap-1 mt-0.5">
                            <User size={8} className="text-slate-500" />
                            <p className="text-[10px] font-bold text-slate-300 uppercase">{getCustomerDisplayName(ticket.customerName, ticket.sequenceNumber, ticket.id)}</p>
                          </div>
                        </div>
                      </div>
                      <div className="text-right flex items-center gap-2">
                        <div>
                          <p className="text-[7px] font-black text-slate-500 uppercase tracking-widest mb-0.5">Premio</p>
                          <p className="text-xs font-black text-emerald-400">${formatCurrency(ticket.totalPrize || 0)}</p>
                        </div>
                        <ChevronRight size={14} className="text-slate-600 group-hover:text-white transition-colors" />
                      </div>
                    </motion.button>
                  ))}
                </div>
              </div>
            ))
          ) : (
            <div className="flex flex-col items-center justify-center py-20 text-center">
              <div className="w-20 h-20 bg-white/5 rounded-full flex items-center justify-center mb-6 text-slate-700">
                <Trophy size={40} />
              </div>
              <h3 className="text-lg font-black text-white uppercase tracking-widest mb-2">No hay ganadores</h3>
              <p className="text-slate-500 text-xs max-w-[200px] mx-auto leading-relaxed">
                {searchTerm ? 'No se encontraron ganadores que coincidan con tu búsqueda.' : 'Aún no se han registrado tickets premiados para los sorteos actuales.'}
              </p>
            </div>
          )}
        </div>
      </div>

      {/* Ticket Detail Modal */}
      {selectedTicket && (
        <TicketModal 
          ticket={selectedTicket.ticket}
          drawSnapshots={selectedTicket.drawSnapshots}
          useStoredPrizes={selectedTicket.useStoredPrizes}
          onClose={() => setSelectedTicket(null)} 
        />
      )}
      {isQrScannerOpen && (
        <Suspense fallback={<div className="fixed inset-0 z-[120] flex items-center justify-center bg-black/80 text-sm font-bold text-white">Cargando lector QR...</div>}>
          <TicketQrScanner onClose={() => setIsQrScannerOpen(false)} onDecode={handleTicketQr} />
        </Suspense>
      )}
    </div>
  );
};
