"use strict";

const { createHash, randomBytes, timingSafeEqual } = require("node:crypto");
const TEMPORARY_PASSWORD = "123456";
const LOCK_MS = 3 * 60_000; // Longer than the callable's 60-second timeout.
const CODE_MINUTES = 15;
const digest = value => createHash("sha256").update(value).digest();

class RecoveryError extends Error {
  constructor(code, message) {
    super(message);
    this.code = code;
  }
}

function fail(code, message) {
  throw new RecoveryError(code, message);
}

function hasOnly(data, key) {
  return data && typeof data === "object" && Object.keys(data).length === 1 && Object.hasOwn(data, key);
}

function createPasswordRecovery({ auth, db, now = Date.now }) {
  async function caller(authorization) {
    const bearer = /^Bearer ([^\s]+)$/i.exec(authorization || "");
    if (bearer) {
      try {
        const token = await auth.verifyIdToken(bearer[1], true); // Also rejects disabled users and revoked sessions.
        if (token.uid && Number.isInteger(token.auth_time)) return token;
      } catch {
        // Never expose or log the token or SDK request.
      }
    }
    fail("unauthenticated", "Vuelve a iniciar sesión para continuar.");
  }

  async function change(authorization, data, reset) {
    let uid;
    let actor;
    let code;
    const invalidCode = () => fail("failed-precondition", "El usuario o el código no es válido, venció o ya fue usado. Pide otro restablecimiento.");
    if (reset) {
      actor = await caller(authorization);
      if (!hasOnly(data, "userId") || typeof data.userId !== "string" || !data.userId.trim() ||
          data.userId.length > 128 || /[/\u0000-\u001f]/.test(data.userId) || [".", ".."].includes(data.userId)) {
        fail("invalid-argument", "Selecciona un usuario válido.");
      }
      if (actor.uid === data.userId) fail("permission-denied", "Usa tu perfil para cambiar tu propia contraseña.");
      uid = data.userId;
      code = randomBytes(16).toString("base64url");
    } else {
      if (!data || Object.keys(data).length !== 4 || data.temporaryPassword !== TEMPORARY_PASSWORD ||
          typeof data.code !== "string" || !/^[A-Za-z0-9_-]{22}$/.test(data.code) ||
          typeof data.email !== "string" || data.email.length > 254) invalidCode();
      if (typeof data.newPassword !== "string" ||
          data.newPassword.trim().length < 6 || data.newPassword.length > 128 || data.newPassword === TEMPORARY_PASSWORD) {
        fail("invalid-argument", "Elige una contraseña distinta de la temporal, de 6 a 128 caracteres.");
      }
      // The one-time code, not the public temporary value or a client-supplied UID,
      // authorizes this recovery. Never give a bearer of 123456 a Firebase session.
      try {
        const account = await auth.getUserByEmail(data.email);
        if (account.disabled) invalidCode();
        uid = account.uid;
      } catch (e) {
        if (e instanceof RecoveryError || ["auth/invalid-email", "auth/user-not-found"].includes(e.code)) invalidCode();
        throw e;
      }
    }

    const users = db.collection("users");
    const target = users.doc(uid);
    const challenge = db.collection("privatePasswordRecovery").doc(uid); // No client rules.
    // Both operations acquire the same lock before touching Auth. A crashed/interrupted
    // operation remains gated; only another Admin reset after expiry can recover it.
    const lock = await db.runTransaction(async tx => {
      if (reset) {
        const a = (await tx.get(users.doc(actor.uid))).data();
        if (a?.role !== "CEO" || a.status !== "active" || a.passwordChangeRequired ||
            actor.auth_time < (a.passwordValidAfter || 0)) {
          fail("permission-denied", "Solo un administrador activo puede restablecer contraseñas.");
        }
      }
      const p = (await tx.get(target)).data();
      if (p?.role !== "VENDEDOR" || p.status !== "active") {
        if (!reset) invalidCode();
        fail("failed-precondition", "Solo se puede recuperar la cuenta de un vendedor activo.");
      }
      if (!reset) {
        const secret = (await tx.get(challenge)).data();
        if (p.passwordChangeRequired !== true || p.passwordResetLockUntil || !Number.isFinite(secret?.expiresAt) ||
            secret.expiresAt <= now() ||
            typeof secret.hash !== "string" || !/^[0-9a-f]{64}$/.test(secret.hash) ||
            !timingSafeEqual(Buffer.from(secret.hash, "hex"), digest(data.code))) invalidCode();
      } else if (p.passwordResetLockUntil > now()) {
        fail("aborted", "Hay un cambio en curso. Espera tres minutos antes de reintentar.");
      }
      if (reset) {
        let account;
        try {
          account = await auth.getUser(uid);
        } catch (e) {
          if (e.code === "auth/user-not-found") fail("failed-precondition", "El usuario no tiene una cuenta de acceso.");
          throw e;
        }
        if (account.disabled || !account.providerData.some(provider => provider.providerId === "password")) {
          fail("failed-precondition", "La cuenta no tiene acceso activo por contraseña.");
        }
      }
      const until = now() + LOCK_MS;
      tx.update(target, { passwordChangeRequired: true, passwordResetLockUntil: until });
      tx.delete(challenge); // Reissue invalidates the previous code; redemption is single-use.
      return until;
    });

    try {
      // Changing a password in Firebase Auth also revokes refresh tokens. The Firestore
      // cutoff additionally rejects already-issued ID tokens after the gate reopens.
      // Quarantine Auth with an undisclosed random secret. A literal shared Auth
      // password would allow direct SDK account changes even while Firestore is gated.
      await auth.updateUser(uid, { password: reset ? randomBytes(32).toString("base64url") : data.newPassword });
      await db.runTransaction(async tx => {
        const p = (await tx.get(target)).data();
        if (p?.passwordResetLockUntil !== lock || p.role !== "VENDEDOR" || p.status !== "active") throw new Error("Recovery interrupted");
        tx.update(target, {
          passwordChangeRequired: reset,
          passwordResetLockUntil: 0,
          passwordValidAfter: Math.floor(now() / 1000) + 1,
        });
        if (reset) tx.set(challenge, { hash: digest(code).toString("hex"), expiresAt: now() + CODE_MINUTES * 60_000 });
      });
    } catch {
      fail("failed-precondition", "No se pudo confirmar el cambio. La cuenta sigue bloqueada; el administrador debe repetir el restablecimiento después de tres minutos.");
    }
    return reset ? { ok: true, code, expiresInMinutes: CODE_MINUTES } : { ok: true };
  }

  return {
    resetUserPassword: (authorization, data) => change(authorization, data, true),
    completeTemporaryPasswordChange: (authorization, data) => change(authorization, data, false),
  };
}

module.exports = { createPasswordRecovery, RecoveryError };
