import React from 'react';
import { Menu } from 'lucide-react';
import { useStore } from '../store/useStore';
import { cn, formatCurrency } from '../utils/helpers';

interface GlobalHeaderProps {
  onMenuClick: () => void;
}

export const GlobalHeader: React.FC<GlobalHeaderProps> = ({ onMenuClick }) => {
  const tickets = useStore((state) => state.tickets);
  const currentUserId = useStore((state) => state.currentUser?.id);
  const currentPage = useStore((state) => state.currentPage);
  const { totalSales, totalCommission, totalPrizes, utility } = React.useMemo(() => {
    const own = tickets.filter((ticket) => ticket.userId === currentUserId);
    const sales = own.reduce((sum, ticket) => sum + ticket.total, 0);
    const commission = Number(own.reduce((sum, ticket) => sum + (ticket.commission || 0), 0).toFixed(2));
    const prizes = own.reduce((sum, ticket) => sum + (ticket.totalPrize || 0), 0);
    return { totalSales: sales, totalCommission: commission, totalPrizes: prizes, utility: Number((sales - commission - prizes).toFixed(2)) };
  }, [tickets, currentUserId]);

  return (
    <header className="sticky top-0 z-50 bg-[#170d2c] border-b border-white/5 h-[50px] flex items-center px-2 shadow-xl">
      {/* Left: Menu Icon */}
      <button 
        onClick={onMenuClick}
        className="text-white opacity-80 hover:opacity-100 transition-opacity p-2 active:scale-90"
      >
        <Menu size={20} />
      </button>

      {currentPage === 'settlement' || currentPage === 'dashboard' ? (
        <div className="flex-1 text-center text-[10px] font-black uppercase tracking-widest text-slate-300">
          {currentPage === 'settlement' ? 'Liquidación' : 'Panel del negocio'}
        </div>
      ) : (
      <div className="flex flex-1 items-center justify-between px-2">
        {/* Ventas */}
        <div className="flex flex-col items-center px-1">
          <span className="text-[8px] font-bold text-white uppercase tracking-widest mb-0.5">Ventas</span>
          <p className="text-[14px] font-black text-white leading-none tracking-tight">
            ${formatCurrency(totalSales)}
          </p>
        </div>

        {/* Separator */}
        <div className="h-6 w-[1px] bg-[#33254a]" />

        {/* Comisión */}
        <div className="flex flex-col items-center px-1">
          <span className="text-[8px] font-bold text-white uppercase tracking-widest mb-0.5">Comisión</span>
          <p className="text-[14px] font-black text-orange-400 leading-none tracking-tight">
            ${formatCurrency(totalCommission)}
          </p>
        </div>

        {/* Separator */}
        <div className="h-6 w-[1px] bg-[#33254a]" />

        {/* Premios */}
        <div className="flex flex-col items-center px-1">
          <span className="text-[8px] font-bold text-white uppercase tracking-widest mb-0.5">Premios</span>
          <p className="text-[14px] font-black text-red-500 leading-none tracking-tight">
            ${formatCurrency(totalPrizes)}
          </p>
        </div>

        {/* Separator */}
        <div className="h-6 w-[1px] bg-[#33254a]" />

        {/* Utilidad */}
        <div className="flex flex-col items-center px-1">
          <span className="text-[8px] font-bold text-white uppercase tracking-widest mb-0.5">Utilidad</span>
          <p className={cn(
            "text-[14px] font-black leading-none tracking-tight",
            utility < 0 ? "text-red-500" : "text-[#22C55E]"
          )}>
            ${formatCurrency(utility)}
          </p>
        </div>
      </div>
      )}
      
    </header>
  );
};
