import { strict as assert } from 'node:assert';
import { encodeEscPosRaster } from './escposRaster';

const pixels = new Uint8ClampedArray([
  0, 0, 0, 255, 255, 255, 255, 255,
  255, 255, 255, 255, 0, 0, 0, 255,
]);
const bytes = encodeEscPosRaster(pixels, 2, 2);

assert.deepEqual(Array.from(bytes.slice(0, 10)), [0x1b, 0x40, 0x1d, 0x76, 0x30, 0, 1, 0, 2, 0]);
assert.equal(bytes[10], 0x80);
assert.equal(bytes[11], 0x40);
assert.deepEqual(Array.from(bytes.slice(-7)), [0x0a, 0x0a, 0x0a, 0x1d, 0x56, 0x42, 0]);