/** Storage for the Worker: an in-memory store (tests, and the default until D1 is bound) and the D1 store (Friends task). */
export function memoryStore() {
  const counters = new Map();
  return {
    counters,
    async bump(key, limit, windowMs, now) {
      const win = Math.floor(now / windowMs);
      const k = key + ":" + win;
      const n = (counters.get(k) || 0) + 1;
      counters.set(k, n);
      return n <= limit;
    },
  };
}
