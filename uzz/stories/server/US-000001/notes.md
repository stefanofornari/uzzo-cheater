# server/US-000001 — Notes

## Plan
- `ste.uzzo.cheater.CheaterServer`: HTTP server on the JDK `com.sun.net.httpserver.HttpServer`
  (no WireMock: it is xtest's test transport, and SSE in US-000005 is simpler with plain
  exchanges). `start()` / `stop()` / `port()`; no handlers yet (US-000002 adds the chat endpoint).
- `ste.uzzo.cheater.CheaterCommand`: picocli command with `--port` (default 8080) and
  `--mocks` (default `${sys:uzzo.cheater.mocks:-mocks}`, so the launcher of US-000006 can point
  it to the bundled examples). Validates that the mocks directory exists, starts the server,
  prints port and mocks directory, then waits until the process is stopped.
- `ste.uzzo.cheater.Main`: `System.exit(new CommandLine(new CheaterCommand()).execute(args))`.
- picocli is declared explicitly in the pom instead of relying on xtest's transitive dependency.

## Decisions
- `--mocks` only selects and reports the directory here: DummyChatModel reads `/llm/mocks/` from
  the classpath, which the launcher (dist/US-000006) sets; the "served from m" scenario moved there.
- Missing mocks directory and invalid port exit with picocli's usage error code (2).
- Tests use a free port instead of 8080; the 8080 default is checked on the parsed command.

## Outcome
- Verified manually: default port 8080, mocks directory printed, 404 until US-000002 adds the
  endpoint, clean stop on SIGTERM (shutdown hook), exit code 2 for `--port abc`.
- `mixinStandardHelpOptions` adds `--help` / `--version`; `--version` reads the pom version from a filtered `uzzo-cheater.properties` resource.
- `--verbose` was added and then removed: logging is configured only by `config/logging.properties`
  (dist/US-000006); the request line (`> <method> <path> model= stream= tool_choice=`, `< status=`)
  is always logged at INFO by `ChatCompletionsHandler`.
