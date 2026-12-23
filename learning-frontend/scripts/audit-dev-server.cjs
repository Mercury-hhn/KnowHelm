process.env.VITE_API_PROXY =
  process.env.VITE_API_PROXY || "http://localhost:8080";
process.argv.push("--host", "localhost", "--port", "5173", "--strictPort");

import("../node_modules/vite/bin/vite.js").catch((error) => {
  console.error(error);
  process.exit(1);
});
