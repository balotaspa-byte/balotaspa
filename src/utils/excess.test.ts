import { strict as assert } from 'node:assert';
import { calculateExcess, formatExcessText } from './excess';
import { isExcessOnlyDrawChange } from './drawUtils';
import type { Draw } from '../store/useStore';

assert.deepEqual(calculateExcess({ '71': 12, '72': 10, '73': 9 }, 10), { '71': 2 });
assert.deepEqual(calculateExcess({ '71': 8 }, 5), { '71': 3 });
assert.deepEqual(calculateExcess({ '71': 38 }, 5, { '71': 8 }), { '71': 30 });
assert.deepEqual(calculateExcess({ '71': 8 }, 5, { '71': 3 }), { '71': 3 });
assert.deepEqual(calculateExcess({ '71': 12 }, null), {});
assert.deepEqual(calculateExcess({ '71': 0.3 }, 0.1), { '71': 0.2 });
assert.deepEqual(calculateExcess({ '00': 2 }, 0), { '00': 2 });
assert.equal(formatExcessText('Sorteo', '1:00 PM', [{ number: '71', pieces: 2 }]), 'Sorteo 1:00 PM\n71-2');

const draw = { id: 'draw', digitsMode: 2, results: ['12', '34', '56'], excessThreshold: 5 } as Draw;
assert.equal(isExcessOnlyDrawChange(draw, { ...draw, excessBaseline: { global: { '71': 8 } } }), true);
assert.equal(isExcessOnlyDrawChange(draw, { ...draw, excessThreshold: 6 }), true);
assert.equal(isExcessOnlyDrawChange(draw, { ...draw, results: ['71', '34', '56'] }), false);
assert.equal(isExcessOnlyDrawChange(draw, { ...draw, digitsMode: 4 }), false);
assert.equal(isExcessOnlyDrawChange(undefined, draw), false);