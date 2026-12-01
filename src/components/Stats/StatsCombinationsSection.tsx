import React from 'react';
import { Layers } from 'lucide-react';
import { Entry } from '../../store/useStore';
import { formatCurrency, formatPlayNumberForDisplay, getPlayTypeAbbreviation } from '../../utils/helpers';

interface CombinationsSectionProps {
  combinations: Entry[];
  onSelect: (combination: Entry) => void;
}

export const StatsCombinationsSection: React.FC<CombinationsSectionProps> = ({ combinations, onSelect }) => {
  if (combinations.length === 0) return null;

  return (
    <div className="mt-6 px-2">
      <h3 className="text-[10px] font-black text-slate-500 uppercase tracking-[0.15em] mb-3 flex items-center gap-2">
        <Layers size={12} className="text-brand-primary" />
        Combinaciones Vendidas
      </h3>
      
      <div className="grid grid-cols-3 gap-1.5">
        {combinations.map((combo, idx) => {
          const isWinningPale = combo.type === 'PALÉ' && Number(combo.prize || 0) > 0;
          return (
          <button
            type="button"
            key={idx} 
            onClick={() => onSelect(combo)}
            aria-label={`Ver tickets de ${combo.type} ${formatPlayNumberForDisplay(combo.number, combo.type)}`}
            className={`relative min-w-0 w-full text-left rounded-lg px-2 py-1.5 shadow-inner transition-colors ${isWinningPale
              ? 'bg-emerald-600/95 border-2 border-white ring-2 ring-yellow-300/80 shadow-[0_0_10px_rgba(74,222,128,0.55)]'
              : 'bg-white/5 border border-white/5 hover:bg-white/10 hover:border-brand-primary/30 active:bg-white/10'}`}
          >
            <span className="block truncate text-[10px] font-black leading-tight text-white">
              {formatPlayNumberForDisplay(combo.number, combo.type)} {getPlayTypeAbbreviation(combo.type)}
            </span>
            <span className="mt-0.5 block truncate text-[9px] font-black leading-tight text-white">
              {combo.type === 'PALÉ'
                ? `$${formatCurrency(combo.amount)}`
                : `${Number.isInteger((combo as any).quantity) ? (combo as any).quantity : Number((combo as any).quantity || combo.pieces).toFixed(2)} pz · $${formatCurrency(combo.amount)}`}
            </span>
            {isWinningPale && (
              <span className="absolute -top-1 -right-1 rounded-full bg-yellow-300 px-1.5 py-0.5 text-[7px] font-black uppercase leading-none text-black ring-1 ring-black/60 shadow-md">
                Premio
              </span>
            )}
          </button>
          );
        })}
      </div>
    </div>
  );
};
