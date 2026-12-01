const SALES_RETENTION_MS = 90 * 24 * 60 * 60 * 1000;
const BATCH_LIMIT = 450;

function ticketExpirationTime(timestamp) {
  return timestamp + SALES_RETENTION_MS;
}

function summaryExpirationTime(businessDayStart) {
  return businessDayStart + 24 * 60 * 60 * 1000 + SALES_RETENTION_MS;
}

async function deleteDocumentsBefore(db, collectionName, field, cutoff, options = {}) {
  const collection = db.collection(collectionName);
  while (true) {
    const expired = await collection.where(field, options.exclusive ? "<" : "<=", cutoff).limit(BATCH_LIMIT).get();
    if (expired.empty) return;
    if (options.recursive) {
      for (const document of expired.docs) await db.recursiveDelete(document.ref);
      continue;
    }
    const batch = db.batch();
    expired.docs.forEach((document) => batch.delete(document.ref));
    await batch.commit();
  }
}

module.exports = { SALES_RETENTION_MS, ticketExpirationTime, summaryExpirationTime, deleteDocumentsBefore };
