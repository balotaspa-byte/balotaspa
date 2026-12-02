const test = require("node:test");
const assert = require("node:assert/strict");
const { createPasswordRecovery } = require("./passwordRecovery");

function fixture() {
  const profiles = new Map([
    ["users/admin", { role: "CEO", status: "active" }], ["users/admin2", { role: "CEO", status: "active" }],
    ["users/seller", { role: "VENDEDOR", status: "active" }], ["users/off", { role: "VENDEDOR", status: "inactive" }],
  ]);
  const writes = [];
  let time = 1700000000000;
  const auth = {
    verifyIdToken: async (uid, checkRevoked) => {
      assert.equal(checkRevoked, true);
      if (uid === "revoked") throw Error();
      return { uid, auth_time: 1700000000 };
    },
    getUser: async () => ({ disabled: false, providerData: [{ providerId: "password" }] }),
    getUserByEmail: async email => {
      if (email === "seller@example.test") return { uid: "seller", disabled: false };
      throw Object.assign(Error(), { code: "auth/user-not-found" });
    },
    updateUser: async (uid, values) => writes.push({ uid, ...values }),
  };
  const db = {
    collection: collection => ({ doc: id => `${collection}/${id}` }),
    runTransaction: async work => {
      const ops = [];
      const result = await work({
        get: async path => ({ data: () => profiles.get(path) }),
        update: (path, data) => ops.push(() => profiles.set(path, { ...profiles.get(path), ...data })),
        delete: path => ops.push(() => profiles.delete(path)),
        set: (path, data) => ops.push(() => profiles.set(path, data)),
      });
      ops.forEach(op => op());
      return result;
    },
  };
  const api = createPasswordRecovery({ auth, db, now: () => time });
  const reset = (by = "admin", target = "seller") => api.resetUserPassword(`Bearer ${by}`, { userId: target });
  const finish = (code, override = {}) => api.completeTemporaryPasswordChange(undefined, {
    email: "seller@example.test", temporaryPassword: "123456", newPassword: "my-private-password", code, ...override,
  });
  return { api, auth, profiles, writes, reset, finish, advance: ms => { time += ms; } };
}

test("only a non-revoked active admin can quarantine another active seller", async () => {
  const { api, reset, profiles, writes } = fixture();
  await assert.rejects(api.resetUserPassword(undefined, { userId: "seller" }), { code: "unauthenticated" });
  await assert.rejects(reset("revoked"), { code: "unauthenticated" });
  for (const [by, target] of [["seller", "seller"], ["seller", "admin"], ["off", "seller"], ["admin", "admin"], ["admin", "admin2"], ["admin", "off"]]) {
    await assert.rejects(reset(by, target));
  }
  await assert.rejects(api.resetUserPassword("Bearer admin", { userId: "seller", newPassword: "injected" }));
  profiles.set("users/admin", { role: "CEO", status: "active", passwordValidAfter: 1700000001 });
  await assert.rejects(reset(), { code: "permission-denied" });
  assert.deepEqual(writes, []);
});

test("private code gates a real Auth replacement; replay, wrong account and public temporary value alone cannot unlock", async () => {
  const { auth, profiles, writes, reset, finish, advance } = fixture();
  const update = auth.updateUser;
  auth.updateUser = async (...args) => {
    assert.equal(profiles.get("users/seller").passwordChangeRequired, true);
    await update(...args);
  };
  const receipt = await reset();
  assert.equal(receipt.expiresInMinutes, 15);
  assert.notEqual(writes[0].password, "123456");
  assert.ok(writes[0].password.length >= 32);
  assert.ok(!JSON.stringify([...profiles]).includes(receipt.code));
  for (const [code, override] of [["", {}], ["A".repeat(22), {}], [receipt.code, { email: "other@example.test" }],
    [receipt.code, { temporaryPassword: "654321" }], [receipt.code, { newPassword: "123456" }], [receipt.code, { userId: "admin" }]]) {
    await assert.rejects(finish(code, override));
  }
  advance(2000);
  assert.deepEqual(await finish(receipt.code), { ok: true });
  assert.deepEqual(writes[1], { uid: "seller", password: "my-private-password" });
  assert.equal(profiles.get("users/seller").passwordChangeRequired, false);
  assert.equal(profiles.get("users/seller").passwordValidAfter, 1700000003);
  assert.ok(!JSON.stringify([...profiles]).includes(writes[1].password));
  await assert.rejects(finish(receipt.code));
  assert.equal(writes.length, 2);
});

test("reissue invalidates the first code, and expiry leaves the account gated", async () => {
  const { profiles, reset, finish, advance } = fixture();
  const first = await reset();
  const next = await reset();
  assert.notEqual(first.code, next.code);
  await assert.rejects(finish(first.code));
  advance(15 * 60_000);
  await assert.rejects(finish(next.code));
  assert.equal(profiles.get("users/seller").passwordChangeRequired, true);
});

test("an interrupted Auth update never releases access or leaves a reusable code", async () => {
  const { auth, profiles, reset, finish, advance } = fixture();
  const first = await reset();
  const workingUpdate = auth.updateUser;
  auth.updateUser = async () => { throw Error("offline"); };
  await assert.rejects(finish(first.code), { code: "failed-precondition" });
  assert.equal(profiles.get("users/seller").passwordChangeRequired, true);
  assert.equal(profiles.has("privatePasswordRecovery/seller"), false);
  await assert.rejects(reset(), { code: "aborted" });
  advance(180001);
  auth.updateUser = workingUpdate;
  const next = await reset();
  await assert.rejects(finish(first.code));
  assert.deepEqual(await finish(next.code), { ok: true });
});
