# dist/US-000006 — Notes

## Decisions
- `maven-assembly-plugin` with `src/main/assembly/bin.xml` (formats `tar.gz` and `dir`, no base
  directory), as uzzo-mcp. Package layout:
  - `bin/uzzo-cheater` (0755, unix line endings, not filtered)
  - `config/uzzo-cheater.conf` (optional `JAVA_OPTS`, sourced by the launcher)
  - `docs/README.md` (filtered with the project version); no `log/` (logs go to the user's data
    directory, see Logging)
  - `mocks/llm/mocks/` — default mocks directory (examples are added by examples/US-000008)
  - `lib/` — `uzzo-cheater-<version>.jar` (manifest with `Main-Class` and `Class-Path`) and its
    runtime libraries.
- No Spring Boot style fat jar (unlike uzzo-mcp): the mocks directory must come first on the
  classpath, so the launcher runs `java -cp "<mocks>:<home>/lib/*" ste.uzzo.cheater.Main`.
- Launcher: resolves symlinks (`readlink -f`); `JAVA_HOME/bin/java`, else `java` on the PATH; checks
  the major version from `java -version` (also the old `1.x` scheme) and stops with
  "Java 21 or later is required" if missing or older; takes `--mocks <dir>` / `--mocks=<dir>`
  relative to the caller's directory, makes it absolute, and passes it both on the classpath and as
  `--mocks` (plus `-Duzzo.cheater.mocks` and `-Duzzo.cheater.home`). Other arguments are forwarded.
- xtest's transitive dependencies are all excluded (JavaFX, WireMock, byte-buddy, ... made the
  package 93 MB); `ste.xtest.llm` needs only LangChain4j, `lazyjava-core`, and `lambda-loop`, which
  are declared explicitly. Package now 11 MB (lib 13 MB, 21 jars).
- Verified by `DistributionIT` (failsafe, `mvn verify`) against `target/uzzo-cheater-<version>/`:
  layout and tar.gz, run from another directory on a port, run through a symlink (`--version`),
  relative `--mocks m` served, Java too old (fake `JAVA_HOME` reporting 17), Java missing.

## Logging
- `config/logging.properties` (0644, with the other `config/` files) configures `java.util.logging`; the launcher passes
  it with `-Djava.util.logging.config.file` and mutes SLF4J's internal start-up warnings with
  `-Dslf4j.internal.verbosity=ERROR`.
- Handlers: `ConsoleHandler` and lazyjava's `ste.lazyjava.logging.FileLogHandler` (lazyjava-core
  0.0.3) with pattern `${dataDir}/logs/${application}.%g.log`, `application = uzzo-cheater`,
  limit 1 MB, 5 files, append; one-line `SimpleFormatter` format (date, level, logger, message).
  `${dataDir}` is the platform data folder (`$XDG_DATA_HOME` or `~/.local/share` on Linux).
- The integration tests set `XDG_DATA_HOME` to a temporary folder, so they do not write in the
  user's data directory.
