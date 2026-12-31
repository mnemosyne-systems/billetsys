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

let safeExternalUrl;
try {
  ({ safeExternalUrl } = await server.ssrLoadModule(
    "/src/utils/navigation.ts",
  ));
} finally {
  await server.close();
}

test("safeExternalUrl accepts http and https URLs and rejects unsafe schemes", () => {
  assert.equal(
    safeExternalUrl("https://github.com/mnemosyne-systems/billetsys/issues/1"),
    "https://github.com/mnemosyne-systems/billetsys/issues/1",
  );
  assert.equal(
    safeExternalUrl("  http://example.com/issue/42  "),
    "http://example.com/issue/42",
  );
  assert.equal(safeExternalUrl("javascript:alert(1)"), undefined);
  assert.equal(
    safeExternalUrl("data:text/html,<script>alert(1)</script>"),
    undefined,
  );
  assert.equal(safeExternalUrl("/relative/path"), undefined);
  assert.equal(safeExternalUrl(""), undefined);
  assert.equal(safeExternalUrl(null), undefined);
});
