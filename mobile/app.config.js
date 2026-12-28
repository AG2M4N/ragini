// Dynamic Expo config — extends app.json.
//
// One codebase, two APK flavours, selected at BUILD time via EAS profiles
// (see eas.json):
//
//   eas build -p android --profile lan         → "Ragini Diagnostic (LAN)"
//                                                  apiBaseUrl = fixed LAN IP
//   eas build -p android --profile tailscale   → "Ragini Diagnostic (Tailscale)"
//                                                  apiBaseUrl = MagicDNS name
//
// The build profile sets RAGINI_VARIANT (and RAGINI_API_BASE_URL). The two
// flavours get different android.package / ios.bundleIdentifier ids so both can
// be installed on one phone side by side.
//
// The GitHub Actions pipelines (.github/workflows/mobile-*.yml) set the same
// two env vars, reading the URL for each flavour out of eas.json.
//
// Plain `expo start` (no env vars) stays in DEV mode: original app name, and
// followMetroHost = true so it auto-follows whatever IP Metro is served from —
// handy when developing on a PC whose LAN IP changes.

const VARIANT = process.env.RAGINI_VARIANT || "lan";
const isBuild = !!process.env.RAGINI_VARIANT;

// Fallback URLs used when a profile doesn't pass RAGINI_API_BASE_URL.
// Edit these (or the env in eas.json) to match your server.
// These are only used if a build profile doesn't pass RAGINI_API_BASE_URL.
// Keep them matching eas.json so a stray build can't point at a dead address.
const FALLBACK_URL = {
  lan:       "http://192.168.1.64:8000",
  tailscale: "http://desktop-9l5ggup.taila94618.ts.net:8000",
};
const LABEL = { lan: "LAN", tailscale: "Tailscale" };

const apiBaseUrl =
  process.env.RAGINI_API_BASE_URL || FALLBACK_URL[VARIANT] || FALLBACK_URL.lan;

module.exports = ({ config }) => {
  const next = {
    ...config,
    extra: {
      ...config.extra,
      apiBaseUrl,
      // Builds use the fixed apiBaseUrl above; dev auto-follows the Metro host.
      followMetroHost: !isBuild,
      variant: VARIANT,
    },
  };

  // Give each built flavour its own name + package id so the LAN and Tailscale
  // apps can coexist on one device. Dev keeps the original name/package.
  if (isBuild) {
    next.name = `${config.name} (${LABEL[VARIANT] || VARIANT})`;
    next.android = {
      ...config.android,
      package: `${config.android.package}.${VARIANT}`,
    };
    next.ios = {
      ...config.ios,
      bundleIdentifier: `${config.ios.bundleIdentifier}.${VARIANT}`,
    };
  }

  return next;
};
