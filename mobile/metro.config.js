// Metro config — workspace + dual-React-proof.
//
// Two things going on here:
//   1. We're in an npm-workspaces monorepo. Metro must look in both
//      mobile/node_modules and the workspace-root node_modules.
//   2. Other workspaces (e.g. web) install their own react/react-dom at
//      the workspace root. If Metro picks those up, mobile crashes with
//      "Invalid hook call". So we force-resolve react & friends to
//      mobile/node_modules unconditionally.

const { getDefaultConfig } = require("expo/metro-config");
const path = require("path");

const projectRoot   = __dirname;
const workspaceRoot = path.resolve(projectRoot, "..");

const config = getDefaultConfig(projectRoot);

// 1. Watch the whole workspace so changes to shared/ hot-reload too
config.watchFolders = [workspaceRoot];

// 2. Look for modules in both this project and the workspace root
config.resolver.nodeModulesPaths = [
  path.resolve(projectRoot, "node_modules"),
  path.resolve(workspaceRoot, "node_modules"),
];

// 3. Keep hierarchical lookup on (so nested deps under react-native resolve)
config.resolver.disableHierarchicalLookup = false;

// 4. Forcefully pin React + react-native to mobile/node_modules. This is
//    what prevents Metro from picking up react@18.3 / react-native@0.85
//    (and similar) that other workspaces drag into the root node_modules.
const PINNED = ["react", "react-dom", "scheduler", "react-native"];

const pinDir = (name) => path.resolve(projectRoot, "node_modules", name);
const fs     = require("node:fs");

config.resolver.resolveRequest = (context, moduleName, platform) => {
  for (const pkg of PINNED) {
    if (moduleName === pkg || moduleName.startsWith(pkg + "/")) {
      const root = pinDir(pkg);
      if (!fs.existsSync(root)) break;  // fall through to default
      const sub = moduleName.slice(pkg.length);
      if (sub === "") {
        // bare package import — resolve via its package.json main
        const pjPath = path.join(root, "package.json");
        const pj     = JSON.parse(fs.readFileSync(pjPath, "utf8"));
        const main   = pj.main || "index.js";
        return { type: "sourceFile", filePath: path.join(root, main) };
      }
      // subpath import like "react/jsx-dev-runtime"
      // Let Metro do its normal subpath resolution from the pinned root
      return context.resolveRequest(
        { ...context, originModulePath: path.join(root, "noop.js") },
        "." + sub,
        platform,
      );
    }
  }
  return context.resolveRequest(context, moduleName, platform);
};

module.exports = config;
