import { Capacitor } from '@capacitor/core';
import { Directory, Filesystem } from '@capacitor/filesystem';
import { Share } from '@capacitor/share';
import { PDFDocument, StandardFonts, rgb, type PDFFont, type PDFPage } from 'pdf-lib';
import { formatCurrency } from './helpers';

const PAGE_WIDTH = 595.28;
const PAGE_HEIGHT = 841.89;
const MARGIN = 36;
const CONTENT_WIDTH = PAGE_WIDTH - MARGIN * 2;

export interface SettlementDrawSummary {
  drawId: string;
  drawName: string;
  drawTime: string;
  sales: number;
  prizes: number;
  commission: number;
  utility: number;
}

export interface SettlementPdfData {
  operatorName: string;
  date: string;
  totals: {
    sales: number;
    prizes: number;
    commission: number;
    utility: number;
  };
  draws: SettlementDrawSummary[];
}

function drawCenteredText(page: PDFPage, text: string, y: number, size: number, font: PDFFont) {
  text = pdfSafeText(text);
  const width = font.widthOfTextAtSize(text, size);
  page.drawText(text, { x: (PAGE_WIDTH - width) / 2, y, size, font, color: rgb(0.08, 0.12, 0.18) });
}

function pdfSafeText(text: string): string {
  return text.normalize('NFD').replace(/\p{Diacritic}/gu, '').replace(/[^\x20-\x7E]/g, ' ');
}

function fitText(text: string, font: PDFFont, size: number, maxWidth: number): string {
  let result = pdfSafeText(text);
  while (result.length > 1 && font.widthOfTextAtSize(result, size) > maxWidth) {
    result = `${result.slice(0, -2)}...`;
  }
  return result;
}

function addPageFooter(document: PDFDocument, font: PDFFont) {
  const pages = document.getPages();
  pages.forEach((page, index) => {
    const label = `Pagina ${index + 1} de ${pages.length}`;
    page.drawText(label, {
      x: PAGE_WIDTH - MARGIN - font.widthOfTextAtSize(label, 8),
      y: 18,
      size: 8,
      font,
      color: rgb(0.42, 0.46, 0.52),
    });
  });
}

export async function createSettlementPdf(data: SettlementPdfData): Promise<Uint8Array> {
  const document = await PDFDocument.create();
  document.setTitle(`Liquidacion final - ${data.date}`);
  document.setSubject('Liquidacion diaria LottoPro');
  document.setCreator('LottoPro');
  const font = await document.embedFont(StandardFonts.Helvetica);
  const bold = await document.embedFont(StandardFonts.HelveticaBold);
  const dark = rgb(0.08, 0.12, 0.18);
  const muted = rgb(0.40, 0.45, 0.52);
  let page = document.addPage([PAGE_WIDTH, PAGE_HEIGHT]);
  let y = PAGE_HEIGHT - MARGIN;

  drawCenteredText(page, 'LIQUIDACION FINAL', y, 17, bold);
  y -= 24;
  drawCenteredText(page, `Fecha: ${data.date}`, y, 10, font);
  y -= 16;
  drawCenteredText(page, `Operador: ${fitText(data.operatorName, font, 10, CONTENT_WIDTH - 80)}`, y, 10, font);
  y -= 28;

  const summaryRows: Array<[string, number]> = [
    ['Ventas brutas', data.totals.sales],
    ['Premios', data.totals.prizes],
    ['Comision', data.totals.commission],
    ['Utilidad', data.totals.utility],
  ];
  const summaryWidth = (CONTENT_WIDTH - 9) / 2;
  const summaryHeight = 43;
  summaryRows.forEach(([label, value], index) => {
    const column = index % 2;
    const row = Math.floor(index / 2);
    const x = MARGIN + column * (summaryWidth + 9);
    const boxY = y - (row + 1) * (summaryHeight + 7);
    const isUtility = label === 'Utilidad';
    page.drawRectangle({
      x,
      y: boxY,
      width: summaryWidth,
      height: summaryHeight,
      color: isUtility ? rgb(0.90, 0.96, 0.92) : rgb(0.96, 0.97, 0.98),
      borderWidth: 0.5,
      borderColor: rgb(0.85, 0.88, 0.90),
    });
    page.drawText(label.toUpperCase(), { x: x + 10, y: boxY + 26, size: 8, font: bold, color: muted });
    const amount = `${value < 0 ? '-' : ''}$${formatCurrency(Math.abs(value))}`;
    page.drawText(amount, { x: x + 10, y: boxY + 9, size: 13, font: bold, color: isUtility ? rgb(0.05, 0.42, 0.28) : dark });
  });
  y -= summaryHeight * 2 + 42;

  page.drawText('RESUMEN POR SORTEO', { x: MARGIN, y, size: 10, font: bold, color: dark });
  y -= 18;
  const widths = [165, 90, 90, 90, CONTENT_WIDTH - 435];
  const headers = ['SORTEO', 'VENTAS', 'PREMIOS', 'COMISION', 'UTILIDAD'];
  const rowHeight = 31;
  const drawTableHeader = () => {
    let x = MARGIN;
    page.drawRectangle({ x: MARGIN, y: y - rowHeight + 3, width: CONTENT_WIDTH, height: rowHeight, color: rgb(0.08, 0.12, 0.18) });
    headers.forEach((header, index) => {
      page.drawText(header, { x: x + 5, y: y - 16, size: 7, font: bold, color: rgb(1, 1, 1) });
      x += widths[index];
    });
    y -= rowHeight;
  };
  drawTableHeader();

  if (data.draws.length === 0) {
    page.drawText('No hay ventas por sorteo para esta fecha.', { x: MARGIN, y: y - 12, size: 9, font, color: muted });
  } else {
    data.draws.forEach((draw, index) => {
      if (y - rowHeight < MARGIN + 22) {
        page = document.addPage([PAGE_WIDTH, PAGE_HEIGHT]);
        y = PAGE_HEIGHT - MARGIN;
        page.drawText('LIQUIDACION FINAL - CONTINUACION', { x: MARGIN, y, size: 9, font: bold, color: dark });
        y -= 18;
        drawTableHeader();
      }
      const values = [
        `${draw.drawName}${draw.drawTime ? ` - ${draw.drawTime}` : ''}`,
        `$${formatCurrency(draw.sales)}`,
        `$${formatCurrency(draw.prizes)}`,
        `$${formatCurrency(draw.commission)}`,
        `${draw.utility < 0 ? '-' : ''}$${formatCurrency(Math.abs(draw.utility))}`,
      ];
      let x = MARGIN;
      values.forEach((value, valueIndex) => {
        page.drawText(fitText(value, valueIndex === 0 ? bold : font, 7.5, widths[valueIndex] - 10), {
          x: x + 5,
          y: y - 16,
          size: 7.5,
          font: valueIndex === 0 ? bold : font,
          color: dark,
        });
        x += widths[valueIndex];
      });
      y -= rowHeight;
    });
  }

  addPageFooter(document, font);
  return document.save();
}

export interface BestSellingPdfData {
  drawName: string;
  drawTime: string;
  date: string;
  totalSold: string;
  category?: string;
  isExcess?: boolean;
  chances: { label: string; detail: string }[];
  combinations: { label: string; detail: string }[];
  chancesGrid?: Record<string, number>;
}

export async function createBestSellingImage(data: BestSellingPdfData): Promise<string> {
  const scale = 2;
  const width = 1800;
  const margin = 64;
  const comboColumns = 6;
  const comboRowHeight = 58;
  const hasChanceGrid = Object.values(data.chancesGrid ?? {}).some((amount) => amount > 0);
  const gridHeight = hasChanceGrid ? 10 * 78 + 9 * 8 : 0;
  const comboRows = Math.ceil(data.combinations.length / comboColumns);
  const height = Math.max(hasChanceGrid ? 1220 : 500, 330 + gridHeight + 90 + comboRows * comboRowHeight + 70);
  const canvas = document.createElement('canvas');
  canvas.width = width * scale;
  canvas.height = height * scale;
  const context = canvas.getContext('2d', { alpha: false });
  if (!context) throw new Error('No se pudo preparar la imagen del reporte.');
  context.scale(scale, scale);
  context.imageSmoothingEnabled = true;
  context.imageSmoothingQuality = 'high';

  context.fillStyle = '#f8fafc';
  context.fillRect(0, 0, width, height);
  context.fillStyle = '#0f172a';
  context.textAlign = 'center';
  context.font = 'bold 42px Arial, sans-serif';
  context.fillText(`Reporte de Ventas - ${data.drawName}`, width / 2, 68);
  context.fillStyle = '#64748b';
  context.font = '22px Arial, sans-serif';
  context.fillText(`${data.drawTime} - ${data.date}`, width / 2, 108);
  if (data.category) {
    context.font = 'bold 18px Arial, sans-serif';
    context.fillText(`FILTRO: ${data.category.toUpperCase()}`, width / 2, 136);
  }

  context.fillStyle = '#16a34a';
  context.fillRect(margin, 154, width - margin * 2, 116);
  context.fillStyle = '#dcfce7';
  context.font = 'bold 20px Arial, sans-serif';
  context.fillText('TOTAL VENDIDO', width / 2, 197);
  context.fillStyle = '#ffffff';
  context.font = 'bold 48px Arial, sans-serif';
  context.fillText(data.totalSold, width / 2, 252);

  const gridX = margin;
  const gridWidth = width - margin * 2;
  const sales = data.chancesGrid ?? {};
  let combosY = 300;
  if (hasChanceGrid) {
    const contentY = 290;
    context.textAlign = 'left';
    context.fillStyle = '#0f172a';
    context.font = 'bold 26px Arial, sans-serif';
    context.fillText(data.isExcess ? 'GRID DE EXCEDENTES' : 'GRID DE CHANCES', gridX, contentY);

    const topChanceNumbers = Object.entries(sales)
      .filter(([, amount]) => amount > 0)
      .sort(([, left], [, right]) => right - left)
      .slice(0, 3)
      .map(([number]) => number);
    const cellGap = 8;
    const cellWidth = (gridWidth - cellGap * 9) / 10;
    const cellHeight = 78;
    for (let row = 0; row < 10; row += 1) {
      for (let column = 0; column < 10; column += 1) {
        const number = (row * 10 + column).toString().padStart(2, '0');
        const amount = sales[number] || 0;
        const x = gridX + column * (cellWidth + cellGap);
        const y = contentY + 26 + row * (cellHeight + cellGap);
        context.fillStyle = amount >= 100 ? '#15803d' : amount >= 10 ? '#22a447' : amount > 0 ? '#88c34a' : '#dbe3ef';
        context.fillRect(x, y, cellWidth, cellHeight);
        context.textAlign = 'center';
        context.fillStyle = '#3f3f46';
        context.font = 'bold 27px Arial, sans-serif';
        context.fillText(number, x + cellWidth / 2, y + 34);
        if (amount > 0) {
          context.fillStyle = topChanceNumbers.includes(number) ? '#ff1f1f' : amount < 10 ? '#111827' : '#ffffff';
          context.font = 'bold 26px Arial, sans-serif';
          context.fillText(`${Number.isInteger(amount) ? amount : amount.toFixed(2)} PCS`, x + cellWidth / 2, y + 64);
        }
      }
    }
    combosY = contentY + 26 + gridHeight;
  }

  const comboGap = 54;
  const comboWidth = 220;
  const comboRowWidth = comboColumns * comboWidth + (comboColumns - 1) * comboGap;
  const comboStartX = gridX + (gridWidth - comboRowWidth) / 2;
  const comboStartY = combosY + 34;
  const showCombinations = data.category !== 'Chances' && data.category !== 'Excedentes';
  if (data.combinations.length > 0 || showCombinations) {
    context.fillStyle = '#0f172a';
    context.font = 'bold 24px Arial, sans-serif';
    context.textAlign = 'left';
    context.fillText('COMBINACIONES VENDIDAS', gridX, combosY + 18);
  }
  if (data.combinations.length === 0) {
    if (showCombinations) {
      context.fillStyle = '#94a3b8';
      context.font = '22px Arial, sans-serif';
      context.textAlign = 'left';
      context.fillText('Sin combinaciones vendidas.', comboStartX, comboStartY + 24);
    }
  } else {
    data.combinations.forEach((item, index) => {
      const column = index % comboColumns;
      const comboRow = Math.floor(index / comboColumns);
      const x = comboStartX + column * (comboWidth + comboGap);
      const y = comboStartY + comboRow * comboRowHeight;
      context.fillStyle = index % 2 === 0 ? '#ffffff' : '#eef2f7';
      context.fillRect(x, y, comboWidth, 46);
      context.strokeStyle = '#cbd5e1';
      context.strokeRect(x, y, comboWidth, 46);
      context.fillStyle = '#0f172a';
      context.font = 'bold 19px Arial, sans-serif';
      context.textAlign = 'left';
      context.fillText(item.label, x + 12, y + 30, comboWidth * 0.53);
      const labelWidth = context.measureText(item.label).width;
      context.fillStyle = index < 3 ? '#ff1f1f' : '#15803d';
      context.font = 'bold 20px Arial, sans-serif';
      context.fillText(item.detail, x + 12 + Math.min(labelWidth, comboWidth * 0.53) + 12, y + 30);
    });
  }

  context.textAlign = 'center';
  context.fillStyle = '#94a3b8';
  context.font = '16px Arial, sans-serif';
  context.fillText('LottoSystem', width / 2, height - 24);
  return canvas.toDataURL('image/png');
}

export async function createBestSellingPdf(data: BestSellingPdfData): Promise<Uint8Array> {
  const document = await PDFDocument.create();
  const font = await document.embedFont(StandardFonts.Helvetica);
  const bold = await document.embedFont(StandardFonts.HelveticaBold);
  const ink = rgb(0.08, 0.12, 0.18);
  const rowHeight = 18;
  let page = document.addPage([PAGE_WIDTH, PAGE_HEIGHT]);
  let y = PAGE_HEIGHT - MARGIN;

  const ensureSpace = (needed: number) => {
    if (y - needed >= MARGIN) return;
    page = document.addPage([PAGE_WIDTH, PAGE_HEIGHT]);
    y = PAGE_HEIGHT - MARGIN;
  };

  const drawSection = (title: string, rows: { label: string; detail: string }[]) => {
    if (rows.length === 0) return;
    ensureSpace(rowHeight * 3);
    page.drawText(pdfSafeText(title), { x: MARGIN, y, size: 12, font: bold, color: ink });
    y -= rowHeight;
    rows.forEach((row, index) => {
      ensureSpace(rowHeight);
      if (index % 2 === 0) {
        page.drawRectangle({ x: MARGIN, y: y - 5, width: CONTENT_WIDTH, height: rowHeight, color: rgb(0.94, 0.96, 0.95) });
      }
      page.drawText(`${index + 1}.`, { x: MARGIN + 6, y, size: 10, font, color: rgb(0.42, 0.46, 0.52) });
      page.drawText(fitText(row.label, bold, 11, CONTENT_WIDTH * 0.5), { x: MARGIN + 36, y, size: 11, font: bold, color: ink });
      const detail = fitText(row.detail, font, 11, CONTENT_WIDTH * 0.4);
      page.drawText(detail, { x: PAGE_WIDTH - MARGIN - 6 - font.widthOfTextAtSize(detail, 11), y, size: 11, font, color: ink });
      y -= rowHeight;
    });
    y -= rowHeight / 2;
  };

  drawCenteredText(page, `Mas vendidos - ${data.drawName}`, y, 16, bold);
  y -= 20;
  drawCenteredText(page, `${data.drawTime} - ${data.date}`, y, 10, font);
  y -= 22;
  if (data.category) {
    drawCenteredText(page, `Filtro: ${data.category}`, y, 9, font);
    y -= 18;
  }

  const boxHeight = 62;
  page.drawRectangle({ x: MARGIN, y: y - boxHeight, width: CONTENT_WIDTH, height: boxHeight, color: rgb(0.09, 0.55, 0.29) });
  const labelText = 'TOTAL VENDIDO';
  const labelWidth = bold.widthOfTextAtSize(labelText, 10);
  page.drawText(labelText, { x: (PAGE_WIDTH - labelWidth) / 2, y: y - 20, size: 10, font: bold, color: rgb(0.85, 1, 0.9) });
  const totalText = pdfSafeText(data.totalSold);
  const totalWidth = bold.widthOfTextAtSize(totalText, 28);
  page.drawText(totalText, { x: (PAGE_WIDTH - totalWidth) / 2, y: y - 50, size: 28, font: bold, color: rgb(1, 1, 1) });
  y -= boxHeight + 26;
  drawSection(data.isExcess ? 'Excedentes (piezas)' : 'Chances (piezas)', data.chances);
  drawSection('Combinaciones (monto)', data.combinations);

  addPageFooter(document, font);
  return document.save();
}

function toBase64(bytes: Uint8Array): string {
  let binary = '';
  const chunkSize = 0x8000;
  for (let offset = 0; offset < bytes.length; offset += chunkSize) {
    binary += String.fromCharCode(...bytes.subarray(offset, offset + chunkSize));
  }
  return btoa(binary);
}

function downloadPdf(bytes: Uint8Array, fileName: string) {
  const url = URL.createObjectURL(new Blob([bytes as BlobPart], { type: 'application/pdf' }));
  const link = document.createElement('a');
  link.href = url;
  link.download = fileName;
  link.click();
  URL.revokeObjectURL(url);
}

export async function shareReportPdf(
  bytes: Uint8Array,
  fileName: string,
  title: string,
  text: string,
  dialogTitle: string,
): Promise<void> {
  if (Capacitor.isNativePlatform()) {
    const saved = await Filesystem.writeFile({
      path: fileName,
      data: toBase64(bytes),
      directory: Directory.Cache,
      recursive: true,
    });
    await Share.share({ title, text, url: saved.uri, dialogTitle });
    return;
  }

  const file = new File([bytes as BlobPart], fileName, { type: 'application/pdf' });
  if (navigator.share && navigator.canShare?.({ files: [file] })) {
    try {
      await navigator.share({ files: [file], title, text });
      return;
    } catch (error) {
      if (error instanceof DOMException && error.name === 'AbortError') return;
      throw error;
    }
  }
  downloadPdf(bytes, fileName);
}
