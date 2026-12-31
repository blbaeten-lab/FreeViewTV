/* Debounced, cancellable live search. No database changes or network requests. */
(function (root) {
  function create(options) {
    const delay = options.delay ?? 220;
    let pending = null;
    let generation = 0;
    function cancel() {
      generation++;
      if (pending !== null) {
        options.clearTimer(pending);
        pending = null;
      }
    }
    function input(composing = false) {
      cancel();
      if (!options.isBrowse()) return;
      options.invalidateActive();
      if (composing) return;
      options.pending();
      const token = generation;
      pending = options.setTimer(() => {
        pending = null;
        if (token === generation && options.isBrowse()) options.render();
      }, delay);
    }
    function submit() {
      cancel();
      if (!options.isBrowse()) return;
      options.invalidateActive();
      options.render();
    }
    return Object.freeze({ input, submit, cancel });
  }
  const api = Object.freeze({ create });
  if (typeof module === "object" && module.exports) module.exports = api;
  else root.EliteSearch372 = api;
})(globalThis);
