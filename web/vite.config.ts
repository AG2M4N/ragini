import { defineConfig } from "vite";
import react from "@vitejs/plugin-react";
import path from "node:path";

// In dev, /api requests proxy to the FastAPI server.
// Change target if your server runs elsewhere.
export default defineConfig({
  plugins: [react()],
  resolve: {
    alias: {
      "@":              path.resolve(__dirname, "src"),
      "@ragini/shared": path.resolve(__dirname, "../shared/src"),
    },
  },
  server: {
    port: 3000,
    host: true,            // bind every LAN interface (same as `vite --host`)
    // Allow opening the app by LAN computer name (http://RAGINI-SERVER:3000) and
    // over Tailscale — not just by IP. Vite otherwise blocks Host headers it
    // doesn't recognise (a DNS-rebinding guard). `true` is acceptable here: the
    // app is only reachable on the clinic LAN / tailnet (never the public
    // internet) and every page still requires login.
    allowedHosts: true,
    proxy: {
      "/api": {
        target: "http://127.0.0.1:8000",
        changeOrigin: true,
        rewrite: (p) => p.replace(/^\/api/, ""),
      },
    },
  },
});
