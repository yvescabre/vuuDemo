---
name: testing-vuu-ignite
description: How to run and end-to-end test the Apache Ignite example Vuu server (UI + websocket RPC), including typeahead behaviour on virtualized session tables.
---

# Testing the Vuu Apache-Ignite example end to end

## Build / run (single JVM, embedded Ignite)

Maven Central may return HTTP 429 from Devin boxes. Use a mirror settings file and offline mode:

```
./mvnw -s /home/ubuntu/mvn-mirror-settings.xml -o -q -pl example/apache-ignite -DskipTests compile
./mvnw -s /home/ubuntu/mvn-mirror-settings.xml -o -q -pl example/apache-ignite dependency:build-classpath -Dmdep.outputFile=/tmp/ignite-cp.txt
```

`example/apache-ignite/.../IgniteVuuMain.scala` has `val runAsIgniteServer = false` by default, which expects a
separately started Ignite node. For a self-contained test run, temporarily flip it to `true` — the same process then
starts Ignite and seeds ~700k ChildOrder rows via `SaveOrdersInIgnite()`. **Revert this edit before finishing** (it is
local test setup, not a code change).

Java 17 needs the `--add-opens` flags listed in `example/apache-ignite/pom.xml` (java.base/java.lang, java.nio,
java.util, java.lang.invoke, java.math, java.time, sun.nio.ch and java.sql/java.sql).

UI build (must build the worker first, otherwise `Could not resolve "./inlined-worker"`):

```
cd vuu-ui && npm install --no-audit --no-fund && npm run build:worker && npm run build:app
```

The Vuu process serves the built app over HTTPS on https://localhost:8443 (accept the self-signed cert) and the
websocket on wss://localhost:8090/websocket. Login accepts any username (AlwaysHappyAuthenticator).

## Running the module unit tests

Surefire/scalatest is not wired for this module; run the scalatest Runner directly:

```
java --add-opens=... -cp "target/classes:target/test-classes:$(cat /tmp/ignite-cp.txt)" \
  org.scalatest.tools.Runner -R "target/classes target/test-classes" -o -s org.finos.vuu.example.ignite.IgniteOrderStoreTest
```

## Typeahead / column-value-provider gotcha (important)

`IGNITE bigOrders2` is a **virtualized session table**. The UI filter-clause typeahead sends
`TypeAheadRpcHandler.getUniqueFieldValues[StartingWith]` with the *blueprint* table `{module:"IGNITE", table:"bigOrders2"}`.
`GenericTypeAheadRpcHandler` resolves that to the empty in-memory blueprint table, so it returns `[]` via
`InMemColumnValueProvider` and the Ignite provider is never called. Symptom: in the filter editor, after choosing a
column and `=`, **no value input renders at all** (the `=` branch renders `null` when there are no suggestions).
This may still be true in your run — verify with a control table (e.g. `METRICS Metrics Tables`), where the
value dropdown does populate.

To exercise the Ignite-backed provider, drive the RPC over the websocket against the **session** table name returned in
`CREATE_VP_SUCCESS.table` (`session:ClientSessionId(SESS-...,user)/simple-bigOrders2_<ts>`). Note `GET_TABLE_LIST` does
not surface session tables — take the name from the CREATE_VP response.

Minimal Node client (needs `npm i ws`); message envelope is
`{requestId, sessionId, token, user, module, body}` with `body = {type:"LOGIN"|"CREATE_VP"|"RPC_CALL", ...}`;
for typeahead use `module:"TYPEAHEAD"`, `service:"TypeAheadRpcHandler"`,
`params:[{table, module}, column]` or `[{table, module}, column, startsWith]`. A working example lives at
`/tmp/wsclient/probe2.js` in sessions that have run this before; recreate it if absent. Connect with
`rejectUnauthorized: false` for the self-signed cert.

## Devin Secrets Needed

none
