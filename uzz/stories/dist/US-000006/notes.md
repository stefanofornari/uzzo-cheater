# dist/US-000006 — Notes

## Decisions
- `maven-assembly-plugin` with `src/main/assembly/bin.xml` (formats `tar.gz` and `dir`, no base
  directory), as uzzo-mcp. Package layout:
  - `bin/uzzo-cheater` (0755, unix line endings, not filtered)
  - `config/uzzo-cheater.conf` (optional `JAVA_OPTS`, sourced by the launcher)
  - `log/`, `docs/README.md` (filtered with the project version)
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

## Open points
- SLF4J warns "No SLF4J providers were found" at start-up (LangChain4j uses SLF4J); harmless, a
  provider or a quiet default can be added with logging to `log/`.
