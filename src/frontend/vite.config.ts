/*
 * Eclipse Public License - v 2.0
 *
 *   THE ACCOMPANYING PROGRAM IS PROVIDED UNDER THE TERMS OF THIS ECLIPSE
 *   PUBLIC LICENSE ("AGREEMENT"). ANY USE, REPRODUCTION OR DISTRIBUTION
 *   OF THE PROGRAM CONSTITUTES RECIPIENT'S ACCEPTANCE OF THIS AGREEMENT.
 */

import { defineConfig } from "vite";
import react from "@vitejs/plugin-react";
import tailwindcss from "@tailwindcss/vite";
import path from "node:path";

const backend = process.env.BILLETSYS_BACKEND_URL || "http://localhost:8080";

// Backend paths that are not pages of the frontend.
const backendPaths = [
  "^/api/",
  "^/logout",
  "^/rss/",
  "^/tickets/export/",
  "^/attachments/\\d+/data",
  "^/reports/(tam/|superuser/)?export",
  "^/mail/",
  "^/q/",
  "^/health",
  "^/metrics",
];

export default defineConfig({
  plugins: [react(), tailwindcss()],
  resolve: {
    alias: {
      "@": path.resolve(__dirname, "./src"),
    },
  },
  base: "/",
  server: {
    host: "localhost",
    port: 5173,
    strictPort: true,
    // Keeps the Host header, so backend redirects stay on this port.
    proxy: Object.fromEntries(
      backendPaths.map((p) => [p, { target: backend, changeOrigin: false }]),
    ),
  },
  build: {
    outDir: "dist",
    emptyOutDir: true,
    assetsDir: "assets",
  },
});
