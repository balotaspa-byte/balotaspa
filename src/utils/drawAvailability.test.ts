import { strict as assert } from 'node:assert';
import { areRegularDrawIds, isRegularDraw } from './drawUtils';
import type { Draw } from '../store/useStore';

const draws: Pick<Draw, 'id' | 'drawType'>[] = [
  { id: 'legacy' },
  { id: 'normal', drawType: 'normal' },
  { id: 'special', drawType: 'special' },
];

assert.deepEqual(draws.filter(isRegularDraw).map((draw) => draw.id), ['legacy', 'normal']);
assert.equal(areRegularDrawIds(['legacy', 'normal'], draws), true);
assert.equal(areRegularDrawIds(['normal', 'special'], draws), false);
assert.equal(areRegularDrawIds(['missing'], draws), false);
