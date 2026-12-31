/*
 * Eclipse Public License - v 2.0
 *
 *   THE ACCOMPANYING PROGRAM IS PROVIDED UNDER THE TERMS OF THIS ECLIPSE
 *   PUBLIC LICENSE ("AGREEMENT"). ANY USE, REPRODUCTION OR DISTRIBUTION
 *   OF THE PROGRAM CONSTITUTES RECIPIENT'S ACCEPTANCE OF THIS AGREEMENT.
 */

import fs from "node:fs";
import http from "node:http";
import https from "node:https";
import path from "node:path";
import type { IncomingMessage, ServerResponse } from "node:http";
import type { Plugin } from "vite";

const keycloak = process.env.KEYCLOAK_SERVER_URL || "http://localhost:8180";
const keystore = path.resolve(
  __dirname,
  "../..",
  process.env.TLS_KEYSTORE_PATH ||
    "src/backend/main/resources/tls/server-keystore.p12",
);

function forwardToKeycloak(req: IncomingMessage, res: ServerResponse) {
  const upstream = http.request(
    new URL(req.url ?? "/", keycloak),
    { method: req.method, headers: req.headers },
    (response) => {
      res.writeHead(response.statusCode ?? 502, response.headers);
      response.pipe(res);
    },
  );
  upstream.on("error", () => {
    if (!res.headersSent) {
      res.writeHead(502, { "Content-Type": "text/plain" });
    }
    res.end("Keycloak is not reachable. Run make platform-start.");
  });
  req.pipe(upstream);
}

// The backend names Keycloak's own address; browsers here use this one.
async function frontendConfig(
  req: IncomingMessage,
  res: ServerResponse,
  backend: string,
) {
  try {
    const response = await fetch(new URL(req.url ?? "/", backend));
    if (!response.ok) {
      throw new Error(`status ${response.status}`);
    }
    const config = await response.json();
    res.writeHead(200, {
      "Content-Type": "application/json",
      "Cache-Control": "no-store",
    });
    res.end(
      JSON.stringify({ ...config, keycloakUrl: `https://${req.headers.host}` }),
    );
  } catch {
    res.writeHead(502, { "Content-Type": "text/plain" });
    res.end("The backend is not reachable.");
  }
}

/**
 * Serves the dev server over HTTPS on a second port, with Keycloak's pages on
 * the same address. Browsers only allow the Keycloak sign-in over HTTPS or on
 * localhost, so other machines have to use this port.
 */
export function httpsForOtherMachines(port: number, backend: string): Plugin {
  return {
    name: "billetsys-https",
    apply: "serve",
    configureServer(server) {
      const plain = server.httpServer;
      if (!plain) {
        return;
      }
      if (!fs.existsSync(keystore)) {
        server.config.logger.warn(`No HTTPS on ${port}: ${keystore} not found`);
        return;
      }
      const secure = https.createServer(
        {
          pfx: fs.readFileSync(keystore),
          passphrase: process.env.TLS_KEYSTORE_PASSWORD || "changeit",
        },
        (req, res) => {
          req.headers["x-forwarded-proto"] = "https";
          req.headers["x-forwarded-host"] = req.headers.host;
          req.headers["x-forwarded-port"] = String(port);
          const { pathname } = new URL(req.url ?? "/", "http://localhost");
          if (/^\/(realms|resources)\//.test(pathname)) {
            forwardToKeycloak(req, res);
          } else if (pathname === "/api/public/frontend-config") {
            void frontendConfig(req, res, backend);
          } else {
            server.middlewares(req, res);
          }
        },
      );
      // Sign-in fails over http from other machines, so send their page loads on.
      server.middlewares.use((req, res, next) => {
        const host = URL.parse(`http://${req.headers.host}`);
        if (
          req.method === "GET" &&
          req.headers.accept?.includes("text/html") &&
          req.headers["x-forwarded-proto"] !== "https" &&
          host?.port === String(server.config.server.port) &&
          !["localhost", "127.0.0.1", "[::1]"].includes(host.hostname)
        ) {
          res.writeHead(302, {
            Location: `https://${host.hostname}:${port}${req.url}`,
          });
          res.end();
          return;
        }
        next();
      });
      // Live reload uses a WebSocket, which Vite accepts on its own server.
      secure.on("upgrade", (...args) => plain.emit("upgrade", ...args));
      secure.on("error", (error) =>
        server.config.logger.error(`HTTPS on ${port}: ${error.message}`),
      );
      plain.once("listening", () => secure.listen(port, "0.0.0.0"));
      plain.once("close", () => {
        secure.close();
        secure.closeAllConnections();
      });
    },
  };
}
