/* global globalThis */
// Where this browser keeps its device keys: IndexedDB, one record per signed-in user. Private keys are non-exportable CryptoKey objects.
// IndexedDB is touched ONLY from here, and only after activation succeeded (spec 9.2 step 4) or when the layer is on and a record is needed.
const DB = "qm-sec";
const STORE = "devices";

const openDb = () =>
  new Promise((resolve, reject) => {
    const req = globalThis.indexedDB.open(DB, 1);
    req.onupgradeneeded = () => req.result.createObjectStore(STORE, { keyPath: "userId" });
    req.onsuccess = () => resolve(req.result);
    req.onerror = () => reject(req.error);
  });

const run = async (mode, fn) => {
  if (!globalThis.indexedDB) {
    const e = new Error("SEC_CLIENT_NOT_READY: IndexedDB is not available");
    e.code = "SEC_CLIENT_NOT_READY";
    throw e;
  }
  const db = await openDb();
  try {
    return await new Promise((resolve, reject) => {
      const tx = db.transaction(STORE, mode);
      const req = fn(tx.objectStore(STORE));
      tx.oncomplete = () => resolve(req ? req.result : undefined);
      tx.onerror = () => reject(tx.error);
      tx.onabort = () => reject(tx.error);
    });
  } finally {
    db.close();
  }
};

export const idbStore = {
  get: (userId) => run("readonly", (s) => s.get(userId)).then((r) => r || null),
  put: (record) => run("readwrite", (s) => s.put(record)),
  remove: (userId) => run("readwrite", (s) => s.delete(userId)),
};

let store = idbStore;
/** Test seam: an in-memory store. */
export const setStore = (s) => {
  store = s || idbStore;
};
export const getStore = () => store;
