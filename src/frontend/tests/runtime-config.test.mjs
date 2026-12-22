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

const runtimeConfig = {
  keycloakUrl: "https://sso.example.com",
  keycloakRealm: "runtime-realm",
  keycloakClientId: "runtime-client",
};

const viteConfig = {
  VITE_KEYCLOAK_URL: "https://vite.example.com",
  VITE_KEYCLOAK_REALM: "vite-realm",
  VITE_KEYCLOAK_CLIENT_ID: "vite-client",
};

function defineEnv({ dev, values = viteConfig }) {
  return {
    "import.meta.env.DEV": JSON.stringify(dev),
    "import.meta.env.VITE_KEYCLOAK_URL": JSON.stringify(
      values.VITE_KEYCLOAK_URL,
    ),
    "import.meta.env.VITE_KEYCLOAK_REALM": JSON.stringify(
      values.VITE_KEYCLOAK_REALM,
    ),
    "import.meta.env.VITE_KEYCLOAK_CLIENT_ID": JSON.stringify(
      values.VITE_KEYCLOAK_CLIENT_ID,
    ),
  };
}

async function withModule(path, { define, mockKeycloak = false }, callback) {
  const server = await createServer({
    logLevel: "silent",
    server: { middlewareMode: true, watch: null, hmr: false },
    appType: "custom",
    define,
    optimizeDeps: { noDiscovery: true, include: [] },
    ssr: { noExternal: mockKeycloak ? true : [] },
    plugins: mockKeycloak
      ? [
          {
            name: "mock-keycloak-js",
            enforce: "pre",
            resolveId(id) {
              if (id === "keycloak-js") return "\0mock-keycloak-js";
            },
            load(id) {
              if (id !== "\0mock-keycloak-js") return;
              return `
                export default class Keycloak {
                  constructor(config) {
                    this.config = config;
                    this.authServerUrl = config.url;
                    this.realm = config.realm;
                    this.clientId = config.clientId;
                  }
                }
              `;
            },
          },
        ]
      : [],
  });
  try {
    const module = await server.ssrLoadModule(path);
    return await callback(module);
  } finally {
    await server.close();
  }
}

function jsonResponse(payload, status = 200) {
  return {
    ok: status >= 200 && status < 300,
    status,
    json: async () => payload,
  };
}

async function withFetch(mockFetch, callback) {
  const originalFetch = globalThis.fetch;
  globalThis.fetch = mockFetch;
  try {
    return await callback();
  } finally {
    globalThis.fetch = originalFetch;
  }
}

test("runtime values win over Vite fallbacks and the config is fetched once", async () => {
  const calls = [];
  await withFetch(
    async (url, init) => {
      calls.push({ url, init });
      return jsonResponse(runtimeConfig);
    },
    async () => {
      await withModule(
        "/src/auth/keycloak.ts",
        { define: defineEnv({ dev: true }), mockKeycloak: true },
        async ({ getKeycloak, resetPasswordUrl }) => {
          const [first, second] = await Promise.all([
            getKeycloak(),
            getKeycloak(),
          ]);

          assert.equal(first, second);
          assert.equal(calls.length, 1);
          assert.equal(calls[0].url, "/api/public/frontend-config");
          assert.equal(calls[0].init.cache, "no-store");
          assert.deepEqual(first.config, {
            url: runtimeConfig.keycloakUrl,
            realm: runtimeConfig.keycloakRealm,
            clientId: runtimeConfig.keycloakClientId,
          });
          assert.equal(
            resetPasswordUrl(first),
            "https://sso.example.com/realms/runtime-realm/login-actions/reset-credentials?client_id=runtime-client",
          );
        },
      );
    },
  );
});

test("dev mode falls back to Vite values when the endpoint is unreachable", async () => {
  await withFetch(
    async () => {
      throw new TypeError("network unavailable");
    },
    async () => {
      await withModule(
        "/src/auth/runtimeConfig.ts",
        { define: defineEnv({ dev: true }) },
        async ({ loadFrontendConfig }) => {
          assert.deepEqual(await loadFrontendConfig(), {
            keycloakUrl: viteConfig.VITE_KEYCLOAK_URL,
            keycloakRealm: viteConfig.VITE_KEYCLOAK_REALM,
            keycloakClientId: viteConfig.VITE_KEYCLOAK_CLIENT_ID,
          });
        },
      );
    },
  );
});

test("production mode fails visibly instead of falling back to localhost", async () => {
  await withFetch(
    async () => {
      throw new TypeError("network unavailable");
    },
    async () => {
      await withModule(
        "/src/auth/runtimeConfig.ts",
        { define: defineEnv({ dev: false }) },
        async ({ loadFrontendConfig }) => {
          await assert.rejects(loadFrontendConfig(), /frontend configuration/i);
        },
      );
    },
  );
});

test("invalid runtime configuration is rejected", async () => {
  const invalidPayloads = [
    { ...runtimeConfig, keycloakUrl: "ftp://sso.example.com" },
    { ...runtimeConfig, keycloakUrl: "not a url" },
    { ...runtimeConfig, keycloakRealm: "   " },
    { ...runtimeConfig, keycloakClientId: "" },
  ];

  await withModule(
    "/src/auth/runtimeConfig.ts",
    { define: defineEnv({ dev: true }) },
    async ({ loadFrontendConfig }) => {
      for (const payload of invalidPayloads) {
        await withFetch(
          async () => jsonResponse(payload),
          async () => {
            await assert.rejects(
              loadFrontendConfig(),
              /frontend configuration/i,
            );
          },
        );
      }
    },
  );
});

test("a failed load can be retried", async () => {
  let attempts = 0;
  await withFetch(
    async () => {
      attempts += 1;
      if (attempts === 1) throw new TypeError("network unavailable");
      return jsonResponse(runtimeConfig);
    },
    async () => {
      await withModule(
        "/src/auth/runtimeConfig.ts",
        { define: defineEnv({ dev: false }) },
        async ({ loadFrontendConfig }) => {
          await assert.rejects(loadFrontendConfig(), /frontend configuration/i);
          assert.deepEqual(await loadFrontendConfig(), runtimeConfig);
          assert.equal(attempts, 2);
        },
      );
    },
  );
});
