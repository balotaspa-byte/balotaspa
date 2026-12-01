export function calculateExcess(
  salesByNumber: Record<string, number>,
  threshold?: number | null,
  baseline?: Record<string, number> | null,
): Record<string, number> {
  if (threshold == null || !Number.isFinite(threshold) || threshold < 0) return {};

  return Object.fromEntries(
    Object.entries(salesByNumber)
      .map(([number, pieces]) => {
        const registeredPieces = baseline?.[number];
        const startAt = Number.isFinite(registeredPieces) && registeredPieces! >= 0
          ? Math.max(threshold, registeredPieces!)
          : threshold;
        return [number, Number((pieces - startAt).toFixed(2))] as const;
      })
      .filter(([, excess]) => excess > 0),
  );
}

export function formatExcessText(drawName: string, drawTime: string, rows: { number: string; pieces: number }[]): string {
  return [`${drawName} ${drawTime}`.trim(), ...rows.map((row) => `${row.number}-${row.pieces}`)].join('\n');
}