import { spawn } from "node:child_process";
import path from "node:path";
import { fileURLToPath } from "node:url";

const __dirname = path.dirname(fileURLToPath(import.meta.url));
const rootDir = path.resolve(__dirname, "..");
const frontendDir = path.join(rootDir, "frontend");
const npmCommand = process.platform === "win32" ? "npm.cmd" : "npm";

const children = [
  spawn(process.execPath, [path.join(__dirname, "server.mjs")], {
    cwd: rootDir,
    stdio: "inherit",
    env: { ...process.env, PORT: process.env.PORT || "8080" }
  }),
  spawn(npmCommand, ["run", "dev:ui"], {
    cwd: frontendDir,
    stdio: "inherit",
    env: process.env
  })
];

for (const child of children) {
  child.on("exit", (code) => {
    if (code && code !== 0) {
      stopAll();
      process.exit(code);
    }
  });
}

process.on("SIGINT", () => {
  stopAll();
  process.exit(0);
});

process.on("SIGTERM", () => {
  stopAll();
  process.exit(0);
});

function stopAll() {
  for (const child of children) {
    if (!child.killed) {
      child.kill();
    }
  }
}
