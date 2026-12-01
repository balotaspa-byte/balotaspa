import React, { useEffect, useState } from 'react';
import { doc, updateDoc } from 'firebase/firestore';
import { Save } from 'lucide-react';
import { auth, db } from '../../firebase';
import { Draw, useStore } from '../../store/useStore';
import { formatAMPM, sortDrawsChronologically } from '../../utils/helpers';

const ExcessDrawRow: React.FC<{ draw: Draw }> = ({ draw }) => {
  const [value, setValue] = useState(draw.excessThreshold == null ? '' : String(draw.excessThreshold));
  const [saving, setSaving] = useState(false);
  const [message, setMessage] = useState('');

  useEffect(() => {
    setValue(draw.excessThreshold == null ? '' : String(draw.excessThreshold));
  }, [draw.excessThreshold]);

  const save = async () => {
    const threshold = value.trim() === '' ? null : Number(value);
    if (threshold !== null && (!Number.isFinite(threshold) || threshold < 0)) {
      setMessage('Introduce una cantidad válida mayor o igual a cero.');
      return;
    }
    if (!auth.currentUser) {
      setMessage('Inicia sesión para guardar.');
      return;
    }
    setSaving(true);
    setMessage('');
    try {
      await updateDoc(doc(db, 'draws', draw.id), { excessThreshold: threshold });
      setMessage('Guardado');
    } catch (error) {
      console.error('Error al guardar el límite de excedentes:', error);
      setMessage('No se pudo guardar. Inténtalo de nuevo.');
    } finally {
      setSaving(false);
    }
  };

  return (
    <div className="rounded-lg border border-white/10 bg-white/5 p-3">
      <div className="flex flex-wrap items-end gap-3">
        <div className="min-w-[140px] flex-1">
          <h3 className="text-sm font-bold text-white">{draw.name}</h3>
          <p className="text-xs text-slate-400">{formatAMPM(draw.drawTime)}{!draw.isActive ? ' · Inactivo' : ''}</p>
        </div>
        <label className="text-xs font-bold text-slate-300">
          Límite en piezas
          <input
            type="number"
            min="0"
            step="any"
            value={value}
            onChange={(event) => { setValue(event.target.value); setMessage(''); }}
            placeholder="Sin límite"
            className="mt-1 block h-10 w-32 rounded-md border border-white/10 bg-[#170d2c] px-3 text-sm text-white outline-none focus:border-brand-primary"
          />
        </label>
        <button type="button" onClick={save} disabled={saving} title={`Guardar límite de ${draw.name}`} aria-label={`Guardar límite de ${draw.name}`} className="flex h-10 w-10 items-center justify-center rounded-md bg-white text-violet-950 disabled:opacity-50">
          <Save size={18} />
        </button>
      </div>
      {message && <p role="status" className="mt-2 text-xs text-slate-300">{message}</p>}
    </div>
  );
};

export const ExcessSettingsSection: React.FC = () => {
  const draws = useStore((state) => state.draws);
  return (
    <div className="space-y-3">
      <h2 className="px-2 text-sm font-black uppercase tracking-widest text-white">Excedentes</h2>
      <p className="px-2 text-xs text-slate-400">El límite es informativo y no restringe las ventas. Déjalo vacío para desactivarlo.</p>
      {sortDrawsChronologically(draws).map((draw) => <ExcessDrawRow key={draw.id} draw={draw} />)}
      {draws.length === 0 && <p className="py-8 text-center text-xs text-slate-500">No hay sorteos configurados.</p>}
    </div>
  );
};