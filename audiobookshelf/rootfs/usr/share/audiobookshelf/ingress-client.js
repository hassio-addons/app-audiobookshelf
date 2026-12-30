/*
 * Serves the web client of Audiobookshelf below the Ingress path.
 *
 * Audiobookshelf runs its client inside of the server, in exactly this way,
 * but can only do so for a single address. See the "ingress-client" service.
 * On starting, the client sets the address in its own files to the one in
 * ROUTER_BASE_PATH.
 */
"use strict";

const http = require("node:http");
const path = require("node:path");

const client = process.env.REACT_CLIENT_PATH;
process.env.NODE_ENV = "production";
process.chdir(client);

const next = require(path.join(client, "node_modules", "next"));

(async () => {
  const app = next({ dev: false, dir: "." });
  await app.prepare();
  http.createServer(app.getRequestHandler()).listen(49001, "127.0.0.1");
})().catch((error) => {
  console.error("Could not start the web client for Ingress:", error);
  process.exit(1);
});
