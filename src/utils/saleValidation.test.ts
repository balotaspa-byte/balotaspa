import { strict as assert } from 'node:assert';
import type { Entry } from '../store/useStore';
import type { DrawEntryGroup } from './ticketUtils';
import { validateSaleGroups } from './saleValidation';

const chance: Entry = { number: '07', type: 'CHANCE', amount: 1, pieces: 1 };
const group: DrawEntryGroup = { drawId: 'a', drawName: 'A', entries: [chance], subtotal: 1 };
const oldGroup: DrawEntryGroup = { ...group, drawId: 'b', entries: [{ ...chance, type: 'PALÉ', number: '1234' }] };

validateSaleGroups(['a'], [group]);
validateSaleGroups(['a'], [{ ...group, entries: [chance, { ...chance, number: '00' }] }]);
assert.throws(() => validateSaleGroups([], []), /un solo sorteo/);
assert.throws(() => validateSaleGroups(['a'], []), /un solo sorteo/);
assert.throws(() => validateSaleGroups(['a'], [group, group]), /un solo sorteo/);
assert.throws(() => validateSaleGroups(['a', 'b'], [group, oldGroup]), /un solo sorteo/);
assert.throws(() => validateSaleGroups(['b'], [group]), /un solo sorteo/);
assert.throws(() => validateSaleGroups(['a'], [{ ...group, entries: [] }]), /chances de dos cifras/);
for (const entry of [
  oldGroup.entries[0],
  { ...chance, type: 'BILLETE' as const },
  { ...chance, type: 'BILLETE_ESPECIAL' as const },
  { ...chance, number: 'ab' },
  { ...chance, number: '7' },
  { ...chance, number: '123' },
]) {
  assert.throws(() => validateSaleGroups(['a'], [{ ...group, entries: [chance, entry] }]), /chances de dos cifras/);
}
