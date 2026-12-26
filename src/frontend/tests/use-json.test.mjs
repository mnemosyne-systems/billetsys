/*
 * Eclipse Public License - v 2.0
 *
 *   THE ACCOMPANYING PROGRAM IS PROVIDED UNDER THE TERMS OF THIS ECLIPSE
 *   PUBLIC LICENSE ("AGREEMENT"). ANY USE, REPRODUCTION OR DISTRIBUTION
 *   OF THE PROGRAM CONSTITUTES RECIPIENT'S ACCEPTANCE OF THIS AGREEMENT.
 */

import assert from "node:assert/strict";
import test from "node:test";
import { createServer } from "vite";

const server = await createServer({
  server: { middlewareMode: true, watch: null, hmr: false },
  appType: "custom",
});

let resolvePendingJsonState;
let resolveFailedJsonState;
try {
  ({ resolvePendingJsonState, resolveFailedJsonState } =
    await server.ssrLoadModule("/src/hooks/useJson.ts"));
} finally {
  await server.close();
}

test("resolvePendingJsonState preserves data across same-ticket background refreshes", () => {
  const previous = { id: 42, title: "Existing ticket" };
  const snapshot = {
    url: "/api/support/tickets/42?refresh=0",
    resetKey: "42",
    loading: false,
    error: "",
    unauthorized: false,
    forbidden: false,
    empty: false,
    data: previous,
  };

  const pending = resolvePendingJsonState(snapshot, {
    keepPreviousData: true,
    resetKey: "42",
  });
  assert.equal(pending.loading, true);
  assert.deepEqual(pending.data, previous);

  const switched = resolvePendingJsonState(snapshot, {
    keepPreviousData: true,
    resetKey: "99",
  });
  assert.equal(switched.loading, true);
  assert.equal(switched.data, null);
});

test("resolveFailedJsonState keeps prior data only when keepPreviousData and resetKey match", () => {
  const previous = { id: 42, title: "Existing ticket" };
  const snapshot = {
    url: "/api/support/tickets/42?refresh=0",
    resetKey: "42",
    loading: false,
    error: "",
    unauthorized: false,
    forbidden: false,
    empty: false,
    data: previous,
  };

  const failedRefresh = resolveFailedJsonState(
    snapshot,
    "/api/support/tickets/42?refresh=1",
    "Network timeout",
    { keepPreviousData: true, resetKey: "42" },
  );
  assert.equal(failedRefresh.loading, false);
  assert.equal(failedRefresh.error, "Network timeout");
  assert.deepEqual(failedRefresh.data, previous);

  const failedSwitch = resolveFailedJsonState(
    snapshot,
    "/api/support/tickets/99?refresh=0",
    "Not found",
    { keepPreviousData: true, resetKey: "99" },
  );
  assert.equal(failedSwitch.error, "Not found");
  assert.equal(failedSwitch.data, null);
});
