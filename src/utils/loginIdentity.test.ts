import { strict as assert } from 'node:assert';
import { loginEmailForUsername, rememberedUsername } from './loginIdentity';

assert.equal(loginEmailForUsername(' ADMIN01 ', 'owner@example.com'), 'owner@example.com');
assert.equal(loginEmailForUsername(' Vendedor01 ', undefined), 'vendedor01@lottopro.system');
assert.throws(() => loginEmailForUsername('admin01', undefined), /Falta configurar/);
assert.throws(() => loginEmailForUsername('user@example.com', 'owner@example.com'), /usuario válido/);
assert.throws(() => loginEmailForUsername('dos palabras', 'owner@example.com'), /usuario válido/);
assert.equal(rememberedUsername('OWNER@example.com', 'owner@example.com'), 'admin01');
assert.equal(rememberedUsername('vendedor01@lottopro.system', undefined), 'vendedor01');
