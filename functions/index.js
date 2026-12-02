const functions = require("firebase-functions");
const admin = require("firebase-admin");
const { onDocumentWritten } = require("firebase-functions/v2/firestore");
const { onSchedule } = require("firebase-functions/v2/scheduler");

admin.initializeApp();

exports.notifyDrawResults = onDocumentWritten(
  { document: "draws/{drawId}", region: "us-central1" },
  async (event) => {
    const change = event.data;
    if (!change?.after.exists) return;
    const before = change.before.exists ? change.before.data() : {};
    const after = change.after.data();
    const results = Array.isArray(after.results) ? after.results : [];
    if (results.length === 0 || JSON.stringify(before.results || []) === JSON.stringify(results)) return;

    const drawName = String(after.name || "Sorteo");
    const tokenSnapshot = await admin.firestore().collectionGroup("pushTokens").get();
    const tokenDocumentsByToken = new Map();
    tokenSnapshot.docs.forEach((tokenDoc) => {
      const tokenData = tokenDoc.data();
      if (tokenData.enabled === false) return;
      const token = tokenData.token;
      if (typeof token !== "string" || !token) return;
      const documents = tokenDocumentsByToken.get(token) || [];
      documents.push(tokenDoc);
      tokenDocumentsByToken.set(token, documents);
    });
    const tokenEntries = Array.from(tokenDocumentsByToken, ([token, documents]) => ({ token, documents }));
    const tokens = tokenEntries.map(({ token }) => token);

    for (let offset = 0; offset < tokens.length; offset += 500) {
      const batchEntries = tokenEntries.slice(offset, offset + 500);
      const response = await admin.messaging().sendEachForMulticast({
        tokens: batchEntries.map(({ token }) => token),
        notification: {
          title: "Resultados disponibles",
          body: `${drawName}: ${results.join(" · ")}`,
        },
        data: {
          type: "draw_results",
          drawId: event.params.drawId,
        },
        android: {
          priority: "high",
          notification: { channelId: "results" },
        },
      });

      const staleTokens = [];
      response.responses.forEach((result, index) => {
        const code = result.error?.code;
        if (code === "messaging/registration-token-not-registered" || code === "messaging/invalid-registration-token") {
          staleTokens.push(...batchEntries[index].documents.map((tokenDoc) => tokenDoc.ref.delete()));
        } else if (!result.success) {
          console.error("No se pudo enviar el aviso de resultados:", code || result.error?.message);
        }
      });
      if (staleTokens.length > 0) await Promise.all(staleTokens);
    }

    console.info("Aviso de resultados enviado", {
      drawId: event.params.drawId,
      tokenCount: tokens.length,
    });
  },
);

const BUSINESS_TIME_ZONE = "America/Panama";
const TWO_HOURS_MS = 2 * 60 * 60 * 1000;
const BATCH_LIMIT = 450;
const { SALES_RETENTION_MS, ticketExpirationTime, summaryExpirationTime, deleteDocumentsBefore } = require("./archiveRetention");
const BET_LIMIT_TYPES = new Set(["PALÉ", "BILLETE", "BILLETE_ESPECIAL"]);

function getBusinessDate(timestamp = Date.now()) {
  const shifted = new Date(timestamp - TWO_HOURS_MS);
  const parts = new Intl.DateTimeFormat("en-CA", {
    timeZone: BUSINESS_TIME_ZONE,
    year: "numeric",
    month: "2-digit",
    day: "2-digit",
  }).formatToParts(shifted);
  const values = Object.fromEntries(parts.map((part) => [part.type, part.value]));
  return `${values.year}-${values.month}-${values.day}`;
}

function startOfBusinessDate(dateKey) {
  const [year, month, day] = dateKey.split("-").map(Number);
  return Date.UTC(year, month - 1, day, 7, 0, 0, 0);
}

function ticketDrawGroups(ticket) {
  if (Array.isArray(ticket.drawEntries) && ticket.drawEntries.length > 0) {
    return ticket.drawEntries;
  }
  return (ticket.drawIds || []).map((drawId, index) => ({
    drawId,
    drawName: ticket.drawNames?.[index] || "Sorteo",
    entries: ticket.entries || [],
    subtotal: (ticket.entries || []).reduce((sum, entry) => sum + Number(entry.amount || 0), 0),
  }));
}

function normalizeBetNumber(type, value) {
    const number = String(value || "");
    if (type !== "PALÉ") return number;
    const digits = number.replace(/\D/g, "");
    if (digits.length !== 4) return number;
    return [digits.slice(0, 2), digits.slice(2, 4)].sort().join("-");
  }

  function ticketBets(ticket) {
    const groups = Array.isArray(ticket?.drawEntries) && ticket.drawEntries.length > 0
      ? ticket.drawEntries
      : (ticket?.drawIds || []).map((drawId) => ({ drawId, entries: ticket?.entries || [] }));
    const totals = new Map();
    groups.forEach((group) => {
      if (typeof group.drawId !== "string" || !Array.isArray(group.entries)) return;
      group.entries.forEach((entry) => {
        const type = String(entry.type || "").toUpperCase();
        if (!BET_LIMIT_TYPES.has(type)) return;
        const number = normalizeBetNumber(type, entry.number);
        const amount = Number(entry.amount);
        if (!number || !Number.isFinite(amount) || amount <= 0) return;
        const key = betKey(group.drawId, type, number);
        totals.set(key, Number(((totals.get(key) || 0) + amount).toFixed(2)));
      });
    });
    return totals;
  }

  function betKey(drawId, type, number) {
    return `${drawId}|${type}|${number}`;
  }

  function parseRequestedBets(bets) {
    if (!Array.isArray(bets) || bets.length > BATCH_LIMIT) {
      throw new functions.https.HttpsError("invalid-argument", "La solicitud de jugadas no es válida.");
    }
    const totals = new Map();
    bets.forEach((bet) => {
      const drawId = String(bet?.drawId || "");
      const type = String(bet?.type || "").toUpperCase();
      const number = normalizeBetNumber(type, bet?.number);
      const amount = Number(bet?.amount);
      if (!drawId || !BET_LIMIT_TYPES.has(type) || !number || !Number.isFinite(amount) || amount <= 0) {
        throw new functions.https.HttpsError("invalid-argument", "Una jugada no tiene datos válidos.");
      }
      const key = betKey(drawId, type, number);
      totals.set(key, Number(((totals.get(key) || 0) + amount).toFixed(2)));
    });
    return totals;
  }

  function currentBusinessDate(timestamp = Date.now()) {
    const shifted = new Date(timestamp - TWO_HOURS_MS);
    const parts = new Intl.DateTimeFormat("en-US", {
      timeZone: BUSINESS_TIME_ZONE,
      year: "numeric",
      month: "2-digit",
      day: "2-digit",
    }).formatToParts(shifted);
    const values = Object.fromEntries(parts.map((part) => [part.type, part.value]));
    return `${values.year}-${values.month}-${values.day}`;
  }

  // Límite fijo por combinación y por sorteo, sumando todos los usuarios.
  function limitForBet() {
    return 5;
  }

  function totalsFromTickets(ticketDocs, businessDate, cutoff) {
    const totals = new Map();
    ticketDocs.forEach((ticketDoc) => {
      const ticket = ticketDoc.data();
      if (Number(ticket.timestamp || 0) < cutoff || currentBusinessDate(Number(ticket.timestamp || 0)) !== businessDate) return;
      ticketBets(ticket).forEach((amount, key) => {
        totals.set(key, Number(((totals.get(key) || 0) + amount).toFixed(2)));
      });
    });
    return totals;
  }

  async function getCurrentTicketBetTotals(db, drawIds, businessDate, excludedTicketId) {
    const cutoff = startOfBusinessDate(businessDate);
    const snapshots = await Promise.all(drawIds.map(async (drawId) => {
      const byDrawIds = db.collection("tickets")
        .where("drawIds", "array-contains", drawId)
        .where("timestamp", ">=", cutoff)
        .orderBy("timestamp", "desc");
      const byLegacyDrawId = db.collection("tickets")
        .where("drawId", "==", drawId)
        .where("timestamp", ">=", cutoff)
        .orderBy("timestamp", "desc");
      const [arraySnapshot, legacySnapshot] = await Promise.all([byDrawIds.get(), byLegacyDrawId.get()]);
      return [...arraySnapshot.docs, ...legacySnapshot.docs];
    }));
    const unique = new Map();
    snapshots.flat().forEach((ticketDoc) => {
      if (ticketDoc.id !== excludedTicketId) unique.set(ticketDoc.id, ticketDoc);
    });
    return totalsFromTickets([...unique.values()], businessDate, cutoff);
  }

  function assertTicketPayload(ticket, uid) {
    if (!ticket || typeof ticket !== "object" || ticket.userId !== uid ||
        !Array.isArray(ticket.drawIds) || ticket.drawIds.length < 1 || ticket.drawIds.length > 20 ||
        !Array.isArray(ticket.drawNames) || ticket.drawNames.length !== ticket.drawIds.length ||
        !Array.isArray(ticket.drawEntries) || ticket.drawEntries.length < 1 || ticket.drawEntries.length > 20 ||
        !Array.isArray(ticket.entries) || ticket.entries.length < 1 || ticket.entries.length > 100 ||
        !Number.isFinite(Number(ticket.total)) || Number(ticket.total) < 0 ||
        !Number.isFinite(Number(ticket.timestamp)) ||
        typeof ticket.customerName !== "string" || !ticket.customerName.trim() || ticket.customerName.length > 100 ||
        !Number.isFinite(Number(ticket.sequenceNumber)) ||
        typeof ticket.sellerName !== "string" || !ticket.sellerName.trim() || ticket.sellerName.length > 100 ||
        !Number.isFinite(Number(ticket.commission)) || Number(ticket.commission) < 0 ||
        !Number.isFinite(Number(ticket.commissionRateApplied)) || Number(ticket.commissionRateApplied) < 0) {
      throw new functions.https.HttpsError("invalid-argument", "El ticket no tiene datos válidos.");
    }
    ticket.drawEntries.forEach((group) => {
      if (typeof group.drawId !== "string" || !ticket.drawIds.includes(group.drawId) ||
          !Array.isArray(group.entries) || group.entries.some((entry) =>
            typeof entry.number !== "string" ||
            !Number.isFinite(Number(entry.amount)) || Number(entry.amount) < 0 ||
            !Number.isFinite(Number(entry.pieces)) || Number(entry.pieces) < 0)) {
        throw new functions.https.HttpsError("invalid-argument", "El detalle del sorteo no es válido.");
      }
    });
  }

  exports.validateTicketBetLimits = functions.https.onCall(async (data, context) => {
    if (!context.auth) {
      throw new functions.https.HttpsError("unauthenticated", "Debes iniciar sesión para validar la jugada.");
    }
    const db = admin.firestore();
    const businessDate = currentBusinessDate();
    const proposed = parseRequestedBets(data?.bets);
    if (proposed.size === 0) return { success: true };
    if (proposed.size > BATCH_LIMIT) {
      throw new functions.https.HttpsError("invalid-argument", "El ticket supera el máximo de combinaciones por operación.");
    }

    const excludedTicketId = typeof data.excludedTicketId === "string" ? data.excludedTicketId : null;
    const keys = [...proposed.keys()];
    const drawIds = [...new Set(keys.map((key) => key.split("|", 1)[0]))];
    const totals = await getCurrentTicketBetTotals(db, drawIds, businessDate, excludedTicketId);

    for (const key of keys) {
      const [, type, number] = key.split("|");
      const currentAmount = totals.get(key) || 0;
      const requestedAmount = proposed.get(key) || 0;
      const limit = limitForBet(type);
      if (currentAmount >= limit - 0.00001 || currentAmount + requestedAmount > limit + 0.00001) {
        const label = type === "PALÉ" ? "Palé" : "Billete";
        return { success: false, message: `La combinación ${label} ${number} alcanzó el límite permitido de $${limit.toFixed(2)} en este sorteo.` };
      }
    }
    return { success: true };
  });

  exports.saveTicketWithBetLimits = functions.https.onCall(async (data, context) => {
    if (!context.auth) {
      throw new functions.https.HttpsError("unauthenticated", "Debes iniciar sesión para guardar el ticket.");
    }
    const ticketId = String(data?.ticketId || "");
    if (!/^[A-Za-z0-9_-]{1,128}$/.test(ticketId)) {
      throw new functions.https.HttpsError("invalid-argument", "El identificador del ticket no es válido.");
    }

    const hasNextTicket = data.ticket !== null;
    const nextTicket = hasNextTicket ? { ...data.ticket, id: ticketId, userId: context.auth.uid } : null;
    if (nextTicket) assertTicketPayload(nextTicket, context.auth.uid);

    const db = admin.firestore();
    const ticketRef = db.collection("tickets").doc(ticketId);

    if (nextTicket) await ticketRef.set(nextTicket);
    else await ticketRef.delete();

    return { success: true };
  });
exports.archiveDailySales = onSchedule({
  schedule: "0 2 * * *",
  timeZone: BUSINESS_TIME_ZONE,
  timeoutSeconds: 540,
  memory: "1GiB",
}, async () => {
  const db = admin.firestore();
  const now = new Date();
  const today = getBusinessDate(now.getTime());
  const cutoff = startOfBusinessDate(today);
  const drawsSnapshot = await db.collection("draws").get();
  // Calendar periods retain their original tickets. The legacy daily cleanup must not move or expire them.
  if (drawsSnapshot.docs.some(d => Array.isArray(d.get("scheduleDays"))) ||
      !(await db.collection("drawPeriods").limit(1).get()).empty) return;
  const drawsById = new Map(drawsSnapshot.docs.map((drawDoc) => [drawDoc.id, drawDoc.data()]));
  const ticketsSnapshot = await db.collection("tickets")
    .where("timestamp", "<", cutoff)
    .orderBy("timestamp", "asc")
    .get();

  const dayGroups = new Map();
  const records = [];
  const archivedTicketIds = new Set();

  ticketsSnapshot.docs.forEach((ticketDoc) => {
    const ticket = ticketDoc.data();
    if (typeof ticket.userId !== "string" || !ticket.userId) {
      console.warn("Skipping ticket without userId during archive", ticketDoc.id);
      return;
    }

    const businessDate = getBusinessDate(Number(ticket.timestamp || 0));
    const dayId = `${businessDate}_${ticket.userId}`;
    const dayGroup = dayGroups.get(dayId) || {
      businessDate,
      expiresAt: admin.firestore.Timestamp.fromMillis(summaryExpirationTime(startOfBusinessDate(businessDate))),
      userId: ticket.userId,
      userName: ticket.sellerName || ticket.customerName || "Usuario",
      sellerId: ticket.sellerId || null,
      ticketIds: new Set(),
      draws: new Map(),
      totalSales: 0,
      totalCommission: 0,
      totalPrizes: 0,
    };
    const rate = typeof ticket.commissionRateApplied === "number"
      ? ticket.commissionRateApplied
      : (Number(ticket.total) > 0 ? Number(ticket.commission || 0) / Number(ticket.total) : 0);

    dayGroup.ticketIds.add(ticketDoc.id);
  const archivedDrawEntries = [];
  const archivedDrawSnapshots = [];
    ticketDrawGroups(ticket).forEach((group) => {
      const drawId = group.drawId;
      if (!drawId) return;
      const entries = Array.isArray(group.entries) ? group.entries : [];
      const totalSales = Number(group.subtotal ?? entries.reduce((sum, entry) => sum + Number(entry.amount || 0), 0));
      const totalCommission = Number((totalSales * rate).toFixed(2));
      const totalPrizes = Number(entries.reduce((sum, entry) => sum + Number(entry.prize || 0), 0).toFixed(2));
      const draw = drawsById.get(drawId) || {};
      const drawSnapshot = {
        id: drawId,
        name: group.drawName || draw.name || "Sorteo",
        drawTime: draw.drawTime || "",
        closeTime: draw.closeTime || "",
        drawTimeSort: draw.drawTimeSort || 0,
        closeTimeSort: draw.closeTimeSort || 0,
        digitsMode: draw.digitsMode || 2,
        drawType: draw.drawType || "normal",
        prizeCount: draw.prizeCount || 3,
        specialPrizeRules: draw.specialPrizeRules || [],
        specialPalePairs: draw.specialPalePairs || [],
        allowedSpecialBets: draw.allowedSpecialBets || { pale: false, billete: false },
        isActive: draw.isActive !== false,
        createdAt: draw.createdAt || 0,
        updatedAt: draw.updatedAt || 0,
        createdBy: draw.createdBy || "",
        updatedBy: draw.updatedBy || "",
        results: Array.isArray(draw.results) ? draw.results : [],
      };
      const drawSummary = dayGroup.draws.get(drawId) || {
        drawId,
        drawName: group.drawName || draw.name || "Sorteo",
        totalSales: 0,
        totalCommission: 0,
        totalPrizes: 0,
        totalTickets: 0,
        ticketIds: new Set(),
        results: drawSnapshot.results,
      };

      drawSummary.totalSales += totalSales;
      drawSummary.totalCommission += totalCommission;
      drawSummary.totalPrizes += totalPrizes;
      drawSummary.ticketIds.add(ticketDoc.id);
      dayGroup.draws.set(drawId, drawSummary);
      dayGroup.totalSales += totalSales;
      dayGroup.totalCommission += totalCommission;
      dayGroup.totalPrizes += totalPrizes;
      archivedDrawEntries.push({ drawId, drawName: drawSnapshot.name, entries, subtotal: totalSales });
      archivedDrawSnapshots.push(drawSnapshot);
    });

    if (archivedDrawEntries.length > 0) {
      records.push({
        id: `${businessDate}_${ticketDoc.id}`,
        businessDate,
        year: Number(businessDate.slice(0, 4)),
        month: Number(businessDate.slice(5, 7)),
        timezone: BUSINESS_TIME_ZONE,
        userId: ticket.userId,
        userName: ticket.sellerName || "Usuario",
        sellerId: ticket.sellerId || null,
        ticketId: ticketDoc.id,
        timestamp: Number(ticket.timestamp || 0),
        ticketSnapshot: { ...ticket, id: ticketDoc.id },
        drawEntries: archivedDrawEntries,
        drawSnapshots: archivedDrawSnapshots,
        expiresAt: admin.firestore.Timestamp.fromMillis(ticketExpirationTime(Number(ticket.timestamp || 0))),
      });
      archivedTicketIds.add(ticketDoc.id);
    }

    dayGroups.set(dayId, dayGroup);
  });

  const writer = db.bulkWriter();
  dayGroups.forEach((dayGroup, dayId) => {
    const draws = Array.from(dayGroup.draws.values()).map((draw) => {
      const { ticketIds, ...summary } = draw;
      return {
        ...summary,
        totalTickets: ticketIds.size,
        totalSales: Number(draw.totalSales.toFixed(2)),
        totalCommission: Number(draw.totalCommission.toFixed(2)),
        totalPrizes: Number(draw.totalPrizes.toFixed(2)),
      };
    });
    writer.set(db.collection("archivesDaily").doc(dayId), {
      businessDate: dayGroup.businessDate,
      year: Number(dayGroup.businessDate.slice(0, 4)),
      month: Number(dayGroup.businessDate.slice(5, 7)),
      timezone: BUSINESS_TIME_ZONE,
      sourceVersion: "scheduled-v1",
      userId: dayGroup.userId,
      userName: dayGroup.userName,
      sellerId: dayGroup.sellerId,
      draws,
      totals: {
        totalSales: Number(dayGroup.totalSales.toFixed(2)),
        totalCommission: Number(dayGroup.totalCommission.toFixed(2)),
        totalPrizes: Number(dayGroup.totalPrizes.toFixed(2)),
        totalUtility: Number((dayGroup.totalSales - dayGroup.totalCommission - dayGroup.totalPrizes).toFixed(2)),
        totalTickets: dayGroup.ticketIds.size,
      },
      archivedAt: admin.firestore.FieldValue.serverTimestamp(),
      expiresAt: dayGroup.expiresAt,
    }, { merge: true });
  });
  records.forEach((record) => {
    const { id, ...data } = record;
    writer.set(db.collection("archiveRecords").doc(id), data, { merge: true });
  });
  await writer.close();

  const archivedTickets = ticketsSnapshot.docs.filter((ticketDoc) => archivedTicketIds.has(ticketDoc.id));
  for (let index = 0; index < archivedTickets.length; index += BATCH_LIMIT) {
    const batch = db.batch();
    archivedTickets.slice(index, index + BATCH_LIMIT).forEach((ticketDoc) => batch.delete(ticketDoc.ref));
    await batch.commit();
  }

  for (let index = 0; index < drawsSnapshot.docs.length; index += BATCH_LIMIT) {
    const batch = db.batch();
    drawsSnapshot.docs.slice(index, index + BATCH_LIMIT).forEach((drawDoc) => {
      batch.update(drawDoc.ref, {
        results: admin.firestore.FieldValue.delete(),
        resultsEnteredAt: admin.firestore.FieldValue.delete(),
      });
    });
    await batch.commit();
  }

  const controls = await db.collection("betsControl").get();
  for (let index = 0; index < controls.docs.length; index += BATCH_LIMIT) {
    const batch = db.batch();
    controls.docs.slice(index, index + BATCH_LIMIT).forEach((controlDoc) => batch.delete(controlDoc.ref));
    await batch.commit();
  }

  await Promise.all([
    deleteDocumentsBefore(db, "archivesDaily", "businessDate", getBusinessDate(now.getTime() - SALES_RETENTION_MS), { exclusive: true, recursive: true }),
    deleteDocumentsBefore(db, "archiveRecords", "timestamp", now.getTime() - SALES_RETENTION_MS),
    deleteDocumentsBefore(db, "tickets", "timestamp", now.getTime() - SALES_RETENTION_MS),
  ]);

  await db.collection("gameSettings").doc("general").set({
    sessionResetAt: admin.firestore.FieldValue.serverTimestamp(),
  }, { merge: true });

  console.log("Daily sales archive completed", {
    businessDate: today,
    ticketCount: archivedTickets.length,
    skippedTicketCount: ticketsSnapshot.size - archivedTickets.length,
    archivedRecordCount: records.length,
    userDayCount: dayGroups.size,
  });
});

exports.createNewUser = functions.https.onCall(async (data, context) => {
  // Ensure the caller is an authenticated user (ideally, check for admin/CEO role)
  if (!context.auth) {
    throw new functions.https.HttpsError(
      "unauthenticated",
      "The function must be called while authenticated."
    );
  }

  const { email, password, displayName, role, commission, pin, sellerId, username } = data;

  if (!email || !password || !displayName) {
      throw new functions.https.HttpsError(
      "invalid-argument",
      "Missing required user data: email, password, or displayName."
    );
  }

  try {
    // Create user in Firebase Authentication
    const userRecord = await admin.auth().createUser({
      email: email,
      password: password,
      displayName: displayName,
    });

    // Create user profile in Firestore
    const userRef = admin.firestore().collection("users").doc(userRecord.uid);
    await userRef.set({
      id: userRecord.uid,
      name: displayName,
      username: username,
      email: email,
      role: role || "seller",
      status: "active",
      commission: commission || 0.15,
      sellerId: sellerId || "N/A",
      pin: pin || "1234",
    });

    return { result: `Successfully created user ${displayName} (${email}) with UID ${userRecord.uid}` };
  } catch (error) {
    console.error("Error creating new user:", error);
    throw new functions.https.HttpsError("internal", "Error creating new user.", error.message);
  }
});

const { createPasswordRecovery, RecoveryError } = require("./passwordRecovery");
const recovery = createPasswordRecovery({ auth: admin.auth(), db: admin.firestore() });
function passwordCallable(change) {
  return functions.runWith({ timeoutSeconds: 60 }).https.onCall(async (data, context) => {
    try {
      return await change(context.rawRequest.get("authorization"), data);
    } catch (e) {
      if (e instanceof RecoveryError) throw new functions.https.HttpsError(e.code, e.message);
      throw new functions.https.HttpsError("internal", "El servicio de contraseñas no pudo confirmar la operación.");
    }
  });
}
exports.resetUserPassword = passwordCallable(recovery.resetUserPassword);
exports.completeTemporaryPasswordChange = passwordCallable(recovery.completeTemporaryPasswordChange);
