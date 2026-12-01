export function encodeEscPosRaster(rgba: Uint8ClampedArray, width: number, height: number, threshold = 168): Uint8Array {
  if (width < 1 || height < 1 || rgba.length < width * height * 4) {
    throw new Error('Imagen raster inválida.');
  }

  const rowBytes = Math.ceil(width / 8);
  const pixels = new Uint8Array(rowBytes * height);

  for (let y = 0; y < height; y += 1) {
    for (let x = 0; x < width; x += 1) {
      const offset = (y * width + x) * 4;
      const luminance = 0.299 * rgba[offset] + 0.587 * rgba[offset + 1] + 0.114 * rgba[offset + 2];
      if (rgba[offset + 3] > 127 && luminance < threshold) {
        pixels[y * rowBytes + Math.floor(x / 8)] |= 0x80 >> (x % 8);
      }
    }
  }

  const header = new Uint8Array([
    0x1b, 0x40,
    0x1d, 0x76, 0x30, 0x00,
    rowBytes & 0xff, (rowBytes >> 8) & 0xff,
    height & 0xff, (height >> 8) & 0xff,
  ]);
  const footer = new Uint8Array([0x0a, 0x0a, 0x0a, 0x1d, 0x56, 0x42, 0x00]);
  const output = new Uint8Array(header.length + pixels.length + footer.length);
  output.set(header);
  output.set(pixels, header.length);
  output.set(footer, header.length + pixels.length);
  return output;
}