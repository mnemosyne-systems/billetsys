/*
 * Eclipse Public License - v 2.0
 *
 *   THE ACCOMPANYING PROGRAM IS PROVIDED UNDER THE TERMS OF THIS ECLIPSE
 *   PUBLIC LICENSE ("AGREEMENT"). ANY USE, REPRODUCTION OR DISTRIBUTION
 *   OF THE PROGRAM CONSTITUTES RECIPIENT'S ACCEPTANCE OF THIS AGREEMENT.
 */

import assert from "node:assert/strict";
import test from "node:test";
import { URL } from "node:url";
import { readFile } from "node:fs/promises";
import { createElement } from "react";
import { Trans } from "react-i18next";
import { renderToStaticMarkup } from "react-dom/server";
import { createServer } from "vite";

const server = await createServer({
  server: { middlewareMode: true, watch: null, hmr: false },
  optimizeDeps: { noDiscovery: true, include: [] },
  appType: "custom",
});
let i18n;
let TranslatedText;
let DynamicTablePickerPlugin;
let advancedSearchChips;
let emptyAdvancedSearchDraft;
let fetchJson;
let postForm;
let postJson;
let ticketIdFromPath;
let AvailabilityBadge;
try {
  ({ default: i18n } = await server.ssrLoadModule("/src/i18n/index.ts"));
  ({ TranslatedText } = await server.ssrLoadModule(
    "/src/i18n/TranslatedText.tsx",
  ));
  ({ DynamicTablePickerPlugin } = await server.ssrLoadModule(
    "/src/components/editor/table-picker-plugin.tsx",
  ));
  ({ advancedSearchChips, emptyAdvancedSearchDraft } =
    await server.ssrLoadModule("/src/utils/advancedSearch.ts"));
  ({ fetchJson, postForm, postJson } =
    await server.ssrLoadModule("/src/utils/api.ts"));
  ({ ticketIdFromPath } = await server.ssrLoadModule(
    "/src/components/common/OranguAssistant.tsx",
  ));
  ({ AvailabilityBadge } = await server.ssrLoadModule(
    "/src/availability/AvailabilityBadge.tsx",
  ));
} finally {
  await server.close();
}

test("German and English catalogs have complete, nonempty matching translations", async () => {
  const catalogs = await Promise.all(
    ["en", "de"].map(async (language) =>
      JSON.parse(
        await readFile(
          new URL(`../src/i18n/${language}.json`, import.meta.url),
        ),
      ),
    ),
  );
  assert.deepEqual(
    Object.keys(catalogs[0]).sort(),
    Object.keys(catalogs[1]).sort(),
  );
  for (const [key, english] of Object.entries(catalogs[0])) {
    const german = catalogs[1][key];
    assert.ok(german.trim(), key);
    assert.deepEqual(
      german.match(/\{\{.*?\}\}/g)?.sort(),
      english.match(/\{\{.*?\}\}/g)?.sort(),
      key,
    );
  }
});

test("rendered captions switch language and unsupported languages fall back to English", async () => {
  await i18n.changeLanguage("de-DE");
  assert.equal(
    renderToStaticMarkup(createElement(TranslatedText, { text: "Save" })),
    "Speichern",
  );
  assert.equal(
    i18n.t("Showing {{start}}–{{end}}", { start: 1, end: 10 }),
    "1–10 werden angezeigt",
  );
  await i18n.changeLanguage("fr");
  assert.equal(
    renderToStaticMarkup(createElement(TranslatedText, { text: "Save" })),
    "Save",
  );
  await i18n.changeLanguage("en");
});

test("dynamic editor labels preserve option identity across language changes", async () => {
  const [option] = DynamicTablePickerPlugin({ queryString: "3x4" });
  const key = option.key;
  await i18n.changeLanguage("de");
  assert.equal(option.getLabel(i18n.t.bind(i18n)), "3x4-Tabelle");
  assert.equal(option.key, key);
  await i18n.changeLanguage("en");
  assert.equal(option.getLabel(i18n.t.bind(i18n)), "3x4 Table");
  assert.equal(option.key, key);
});

test("rich translations preserve the displayed Bugzilla parameter", async () => {
  await i18n.changeLanguage("de");
  try {
    const html = renderToStaticMarkup(
      createElement(Trans, {
        i18nKey:
          "Export with field names by removing <parameter>human=1</parameter> from the Bugzilla URL.",
        components: { parameter: createElement("span") },
      }),
    );
    assert.ok(html.includes("Exportieren Sie mit Feldnamen"));
    assert.ok(html.includes("<span>human=1</span>"));
  } finally {
    await i18n.changeLanguage("en");
  }
});

test("translated search chips preserve filter IDs and user-entered values", async () => {
  const draft = {
    ...emptyAdvancedSearchDraft(),
    q: "Company: Save",
    categoryId: "1",
    statuses: ["Closed"],
  };
  const lookups = { categories: [{ id: 1, name: "Save" }] };
  const english = advancedSearchChips(draft, lookups);
  await i18n.changeLanguage("de");
  try {
    const german = advancedSearchChips(draft, lookups, i18n.t.bind(i18n));
    assert.deepEqual(
      german.map((chip) => chip.id),
      english.map((chip) => chip.id),
    );
    assert.equal(
      german.find((chip) => chip.id === "q").label,
      "Text: Company: Save",
    );
    assert.equal(
      german.find((chip) => chip.id === "categoryId").label,
      "Kategorie: Save",
    );
    assert.equal(
      german.find((chip) => chip.id === "status:Closed").label,
      "Status: Geschlossen",
    );
    assert.equal(
      english.find((chip) => chip.id === "status:Closed").label,
      "Status: Closed",
    );
  } finally {
    await i18n.changeLanguage("en");
  }
});

test("translated request errors retain the failed URL", async () => {
  const url = "/api/tickets?query=A%20B&next=%3Cscript%3E";
  try {
    await i18n.changeLanguage("en");
    assert.equal(
      i18n.t("Unable to load {{url}}", { url }),
      `Unable to load ${url}`,
    );
    await i18n.changeLanguage("de");
    assert.equal(
      i18n.t("Unable to load {{url}}", { url }),
      `Die Daten von ${url} konnten nicht geladen werden.`,
    );
  } finally {
    await i18n.changeLanguage("en");
  }
});

test("administration summaries pluralize their counts", async () => {
  const label = (noun, count) => i18n.t(`${noun} count`, { count });
  try {
    await i18n.changeLanguage("en");
    assert.equal(label("Company", 2), "2 companies");
    assert.equal(label("User", 4), "4 users");
    assert.equal(label("Entitlement", 3), "3 entitlements");
    assert.equal(label("Level", 3), "3 levels");
    assert.equal(label("Category", 3), "3 categories");
    assert.equal(label("Field", 0), "0 fields");
    assert.equal(label("Article", 1), "1 article");
    await i18n.changeLanguage("de");
    assert.equal(label("Category", 1), "1 Kategorie");
    assert.equal(label("Category", 3), "3 Kategorien");
  } finally {
    await i18n.changeLanguage("en");
  }
});

test("api helpers and availability badges localize client errors and scope labels", async () => {
  const originalFetch = globalThis.fetch;
  try {
    await i18n.changeLanguage("de");
    globalThis.fetch = async () => ({
      ok: false,
      status: 401,
      type: "basic",
      text: async () => "",
    });
    await assert.rejects(() => fetchJson("/api/tickets"), {
      message: "Sie müssen sich erneut anmelden.",
    });

    globalThis.fetch = async () => ({
      ok: false,
      status: 403,
      type: "basic",
      text: async () => "",
    });
    await assert.rejects(() => postForm("/api/tickets", []), {
      message: "Sie haben keinen Zugriff auf diese Aktion.",
    });

    globalThis.fetch = async () => ({
      ok: false,
      status: 500,
      type: "basic",
      text: async () => "<!doctype html><html><body>Error</body></html>",
    });
    await assert.rejects(() => postForm("/api/tickets", []), {
      message: "Speichern fehlgeschlagen.",
    });

    assert.ok(
      renderToStaticMarkup(
        createElement(AvailabilityBadge, { scope: "PERSONAL" }),
      ).includes("Persönlich"),
    );
    assert.equal(
      ticketIdFromPath("/support/tickets/42"),
      42,
      "resolves support ticket id from path",
    );
    assert.equal(
      ticketIdFromPath("/user/tickets/108"),
      108,
      "resolves user ticket id from path",
    );
    assert.equal(
      ticketIdFromPath("/superuser/tickets/7"),
      7,
      "resolves superuser ticket id from path",
    );
    assert.equal(
      ticketIdFromPath("/support/tickets/open"),
      undefined,
      "ignores non-numeric ticket routes",
    );
  } finally {
    globalThis.fetch = originalFetch;
    await i18n.changeLanguage("en");
  }
});

test("postJson localizes authorization and fallback errors", async () => {
  const originalFetch = globalThis.fetch;
  const send = () => postJson("/api/orangu/chat", { prompt: "Help" });
  try {
    await i18n.changeLanguage("de");
    for (const [status, message] of [
      [401, "Sie müssen sich erneut anmelden."],
      [403, "Sie haben keinen Zugriff auf diese Aktion."],
    ]) {
      globalThis.fetch = async () => ({ ok: false, status });
      await assert.rejects(send, { message });
    }
    for (const body of ["", "<!doctype html><html><body>502</body></html>"]) {
      globalThis.fetch = async () => ({
        ok: false,
        status: 502,
        text: async () => body,
      });
      await assert.rejects(send, {
        message: "orangu konnte nicht erreicht werden",
      });
    }
    await i18n.changeLanguage("en");
    globalThis.fetch = async () => ({
      ok: false,
      status: 502,
      text: async () => "",
    });
    await assert.rejects(send, { message: "Unable to contact orangu" });
    assert.equal(
      ticketIdFromPath("/support/tickets/42"),
      42,
      "resolves support ticket id from path",
    );
    assert.equal(
      ticketIdFromPath("/user/tickets/108"),
      108,
      "resolves user ticket id from path",
    );
    assert.equal(
      ticketIdFromPath("/superuser/tickets/7"),
      7,
      "resolves superuser ticket id from path",
    );
    assert.equal(
      ticketIdFromPath("/support/tickets/open"),
      undefined,
      "ignores non-numeric ticket routes",
    );
  } finally {
    globalThis.fetch = originalFetch;
    await i18n.changeLanguage("en");
  }
});
