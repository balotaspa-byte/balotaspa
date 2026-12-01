import React, { useEffect, useRef, useState } from 'react';
import { BrowserMultiFormatReader, type IScannerControls } from '@zxing/browser';
import { Camera, FileImage, LoaderCircle, RotateCcw, X } from 'lucide-react';

interface TicketQrScannerProps {
  onClose: () => void;
  onDecode: (value: string) => Promise<void>;
}

type ScanMode = 'camera' | 'image';

const getScanErrorMessage = (error: unknown): string => {
  if (error instanceof Error && error.name === 'NotAllowedError') {
    return 'Permite el acceso a la cámara o selecciona una imagen del ticket.';
  }
  if (error instanceof Error && error.name === 'NotFoundError') {
    return 'No se encontró una cámara disponible. Puedes leer el QR desde una imagen.';
  }
  return error instanceof Error ? error.message : 'No se pudo leer ese código QR.';
};

const TicketQrScanner: React.FC<TicketQrScannerProps> = ({ onClose, onDecode }) => {
  const videoRef = useRef<HTMLVideoElement>(null);
  const imageInputRef = useRef<HTMLInputElement>(null);
  const controlsRef = useRef<IScannerControls | null>(null);
  const decodeHandlerRef = useRef(onDecode);
  const [mode, setMode] = useState<ScanMode>('camera');
  const [cameraAttempt, setCameraAttempt] = useState(0);
  const [isProcessing, setIsProcessing] = useState(false);
  const [error, setError] = useState<string | null>(null);

  useEffect(() => {
    decodeHandlerRef.current = onDecode;
  }, [onDecode]);

  useEffect(() => {
    if (mode !== 'camera' || !videoRef.current) return;

    let cancelled = false;
    const reader = new BrowserMultiFormatReader();
    reader.decodeFromVideoDevice(undefined, videoRef.current, (result, _decodeError, controls) => {
      if (!result || cancelled || isProcessing) return;
      controls.stop();
      controlsRef.current = null;
      setIsProcessing(true);
      setError(null);
      void decodeHandlerRef.current(result.getText())
        .then(onClose)
        .catch((decodeError: unknown) => {
          setError(getScanErrorMessage(decodeError));
        })
        .finally(() => setIsProcessing(false));
    }).then((controls) => {
      controlsRef.current = controls;
      if (cancelled) controls.stop();
    }).catch((cameraError: unknown) => {
      if (!cancelled) setError(getScanErrorMessage(cameraError));
    });

    return () => {
      cancelled = true;
      controlsRef.current?.stop();
      controlsRef.current = null;
    };
  }, [mode, cameraAttempt, onClose]);

  useEffect(() => () => {
    controlsRef.current?.stop();
    controlsRef.current = null;
  }, []);

  const handleImageSelected = async (event: React.ChangeEvent<HTMLInputElement>) => {
    const file = event.target.files?.[0];
    event.target.value = '';
    if (!file) return;

    setIsProcessing(true);
    setError(null);
    const imageUrl = URL.createObjectURL(file);
    try {
      const result = await new BrowserMultiFormatReader().decodeFromImageUrl(imageUrl);
      await decodeHandlerRef.current(result.getText());
      onClose();
    } catch (imageError) {
      setError(getScanErrorMessage(imageError));
    } finally {
      URL.revokeObjectURL(imageUrl);
      setIsProcessing(false);
    }
  };

  return (
    <div className="fixed inset-0 z-[120] flex items-center justify-center bg-black/80 px-4 py-6" role="presentation">
      <section
        role="dialog"
        aria-modal="true"
        aria-labelledby="ticket-qr-title"
        className="w-full max-w-sm overflow-hidden rounded-2xl border border-white/10 bg-[#170d2c] text-white shadow-2xl"
      >
        <header className="flex items-center justify-between border-b border-white/10 px-4 py-3">
          <div>
            <h2 id="ticket-qr-title" className="text-sm font-black uppercase">Verificar ticket</h2>
            <p className="mt-1 text-xs text-slate-400">Escanea el QR original del comprobante</p>
          </div>
          <button type="button" onClick={onClose} aria-label="Cerrar lector" className="rounded-lg p-2 text-slate-300 hover:bg-white/10">
            <X size={18} />
          </button>
        </header>

        <div className="grid grid-cols-2 gap-1 border-b border-white/10 p-2">
          <button
            type="button"
            onClick={() => { setError(null); setMode('camera'); }}
            aria-pressed={mode === 'camera'}
            className={`flex h-10 items-center justify-center gap-2 rounded-lg text-xs font-bold ${mode === 'camera' ? 'bg-white text-violet-950' : 'text-slate-300 hover:bg-white/5'}`}
          >
            <Camera size={16} /> Cámara
          </button>
          <button
            type="button"
            onClick={() => { setError(null); setMode('image'); }}
            aria-pressed={mode === 'image'}
            className={`flex h-10 items-center justify-center gap-2 rounded-lg text-xs font-bold ${mode === 'image' ? 'bg-white text-violet-950' : 'text-slate-300 hover:bg-white/5'}`}
          >
            <FileImage size={16} /> Imagen
          </button>
        </div>

        <div className="space-y-3 p-4">
          {mode === 'camera' ? (
            <>
              <div className="aspect-[4/3] overflow-hidden rounded-xl bg-black">
                <video ref={videoRef} autoPlay muted playsInline className="h-full w-full object-cover" />
              </div>
              <p className="text-center text-xs text-slate-400">Centra el código QR dentro del recuadro.</p>
              {error && (
                <button type="button" onClick={() => { setError(null); setCameraAttempt((attempt) => attempt + 1); }} className="flex w-full items-center justify-center gap-2 rounded-xl border border-white/10 py-2.5 text-xs font-bold text-white">
                  <RotateCcw size={15} /> Reintentar cámara
                </button>
              )}
            </>
          ) : (
            <>
              <input ref={imageInputRef} type="file" accept="image/*" onChange={handleImageSelected} className="sr-only" />
              <button
                type="button"
                onClick={() => imageInputRef.current?.click()}
                disabled={isProcessing}
                className="flex aspect-[4/3] w-full flex-col items-center justify-center gap-3 rounded-xl border border-dashed border-white/20 bg-white/[0.03] text-slate-200 disabled:opacity-50"
              >
                {isProcessing ? <LoaderCircle size={28} className="animate-spin text-brand-primary" /> : <FileImage size={28} className="text-brand-primary" />}
                <span className="text-xs font-bold">Elegir imagen del ticket</span>
              </button>
              <p className="text-center text-xs text-slate-400">Selecciona una foto o captura que contenga el QR completo.</p>
            </>
          )}
          {isProcessing && <p className="text-center text-xs font-bold text-white">Validando ticket...</p>}
          {error && <p role="alert" className="rounded-lg border border-rose-400/20 bg-rose-400/10 p-3 text-center text-xs font-semibold text-rose-300">{error}</p>}
        </div>
      </section>
    </div>
  );
};

export default TicketQrScanner;