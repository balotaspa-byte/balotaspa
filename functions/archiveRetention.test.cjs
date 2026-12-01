const assert = require("node:assert/strict");
const { SALES_RETENTION_MS, ticketExpirationTime, summaryExpirationTime, deleteDocumentsBefore } = require("./archiveRetention");

async function test() {
  const soldAt = Date.parse("2026-03-05T12:00:00Z");
  assert.equal(ticketExpirationTime(soldAt) - soldAt, 90 * 24 * 60 * 60 * 1000);
  const dayStart = Date.parse("2026-03-05T07:00:00Z");
  assert.equal(summaryExpirationTime(dayStart), Date.parse("2026-06-04T07:00:00Z"));
  const now = ticketExpirationTime(soldAt);
  const docs = [
    { ref: "expired", timestamp: soldAt },
    { ref: "newer", timestamp: soldAt + 1 },
  ];
  const db = {
    collection(name) {
      assert.equal(name, "archiveRecords");
      return {
        where(field, op, cutoff) {
          assert.equal(field, "timestamp");
          assert.equal(op, "<=");
          return {
            limit() {
              return {
                async get() {
                  const matches = docs.filter((doc) => doc.timestamp <= cutoff);
                  return { empty: matches.length === 0, docs: matches };
                },
              };
            },
          };
        },
      };
    },
    batch() {
      const deleted = [];
      return {
        delete(ref) { deleted.push(ref); },
        async commit() {
          for (const ref of deleted) docs.splice(docs.findIndex((doc) => doc.ref === ref), 1);
        },
      };
    },
  };
  await deleteDocumentsBefore(db, "archiveRecords", "timestamp", now - SALES_RETENTION_MS);
  assert.deepEqual(docs.map((doc) => doc.ref), ["newer"]);

  const summaries = [
    { ref: "old-with-subcollections", businessDate: "2026-03-04" },
    { ref: "boundary", businessDate: "2026-03-05" },
  ];
  const recursivelyDeleted = [];
  const summariesDb = {
    collection(name) {
      assert.equal(name, "archivesDaily");
      return {
        where(field, op, cutoff) {
          assert.equal(field, "businessDate");
          assert.equal(op, "<");
          return {
            limit() {
              return {
                async get() {
                  const matches = summaries.filter((doc) => doc.businessDate < cutoff);
                  return { empty: matches.length === 0, docs: matches };
                },
              };
            },
          };
        },
      };
    },
    async recursiveDelete(ref) {
      recursivelyDeleted.push(ref);
      summaries.splice(summaries.findIndex((doc) => doc.ref === ref), 1);
    },
  };
  await deleteDocumentsBefore(summariesDb, "archivesDaily", "businessDate", "2026-03-05", { exclusive: true, recursive: true });
  assert.deepEqual(recursivelyDeleted, ["old-with-subcollections"]);
  assert.equal(summaries[0].ref, "boundary");
}

test().catch((error) => {
  console.error(error);
  process.exitCode = 1;
});
