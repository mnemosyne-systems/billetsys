/*
 * Eclipse Public License - v 2.0
 *
 *   THE ACCOMPANYING PROGRAM IS PROVIDED UNDER THE TERMS OF THIS ECLIPSE
 *   PUBLIC LICENSE ("AGREEMENT"). ANY USE, REPRODUCTION OR DISTRIBUTION
 *   OF THE PROGRAM CONSTITUTES RECIPIENT'S ACCEPTANCE OF THIS AGREEMENT.
 */

import { defineConfig, loadEnv } from "vite";
import react from "@vitejs/plugin-react";
import tailwindcss from "@tailwindcss/vite";
import fs from "node:fs";
import type { IncomingMessage } from "node:http";
import path from "node:path";
import { httpsForOtherMachines } from "./vite-https";

const backend = process.env.BILLETSYS_BACKEND_URL || "http://localhost:8080";
const port = 5173;
const httpsPort = 5443;
const allowedHosts = (
  loadEnv("development", __dirname, "BILLETSYS_").BILLETSYS_ALLOWED_HOSTS ?? ""
)
  .split(",")
  .map((host) => host.trim())
  .filter(Boolean);
const publicDir = path.resolve(__dirname, "public");

// Set on every request forwarded to the backend. Quinoa there passes GET
// requests on to this server before the backend's own routes, keeping their
// headers, so this marker or the backend's Host header shows that a request
// came from Quinoa. Those are answered here, never forwarded back.
const forwardedHeader = "x-billetsys-vite";

const vitePaths = [
  "/src/",
  "/@vite/",
  "/@react-refresh",
  "/@id/",
  "/@fs/",
  "/node_modules/",
  "/__vite",
];

function isPublicFile(pathname: string): boolean {
  try {
    const file = path.join(publicDir, decodeURIComponent(pathname));
    return (
      file.startsWith(publicDir + path.sep) &&
      fs.statSync(file, { throwIfNoEntry: false })?.isFile() === true
    );
  } catch {
    return false;
  }
}

function servedByVite(req: IncomingMessage): boolean {
  const requestedPort = req.headers.host?.split(":").pop();
  if (
    req.headers[forwardedHeader] ||
    (requestedPort !== `${port}` && requestedPort !== `${httpsPort}`)
  ) {
    return true;
  }
  if (req.method === "GET" && req.headers.accept?.includes("text/html")) {
    return true;
  }
  const pathname = new URL(req.url ?? "/", "http://localhost").pathname;
  return (
    vitePaths.some((p) => pathname.startsWith(p)) || isPublicFile(pathname)
  );
}

export default defineConfig({
  plugins: [react(), tailwindcss(), httpsForOtherMachines(httpsPort, backend)],
  resolve: {
    alias: {
      "@": path.resolve(__dirname, "./src"),
    },
  },
  base: "/",
  server: {
    host: "0.0.0.0",
    port,
    strictPort: true,
    allowedHosts,
    proxy: {
      "/": {
        target: backend,
        // Keeps the Host header, so backend redirects stay on this port.
        changeOrigin: false,
        headers: { [forwardedHeader]: "1" },
        bypass: (req) => (servedByVite(req) ? req.url : undefined),
      },
    },
  },
  build: {
    outDir: "dist",
    emptyOutDir: true,
    assetsDir: "assets",
  },
});
