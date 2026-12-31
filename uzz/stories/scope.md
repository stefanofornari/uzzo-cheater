# Project Name: uzzo-cheater
**Version:** 0.0.0

## Overall Description

uzzo-cheater is an LLM simulator: a standalone, easily installable server that
an LLM agent talks to through the OpenAI chat API and that answers with
scripted, deterministic responses instead of a real model.

It reuses the mock framework of the xtest project (`ste.xtest.llm`, in
particular `AIMockServer`, a WireMock + picocli server) and turns it into a
distributable binary. Decisions taken:

* **Reuse**: xtest is a Maven dependency, not copied code. uzzo-cheater either
  extends `ste.xtest.llm.AIMockServer` or provides its own server built on the
  same framework; generic fixes belong upstream in xtest.
* **License**: same as xtest — GNU Affero General Public License version 3,
  with the xtest license header on every source file.
* **Server** (`server` domain): an OpenAI chat-completions HTTP front end
  over xtest's `DummyChatModel` / `DummyStreamingChatModel`. The server only
  translates OpenAI JSON to a LangChain4j `ChatRequest` and the `ChatResponse`
  back; all simulated behaviour is DummyChatModel's and is not replicated:
  * *Mocks*: `use mock <file>` returns the mock file content; with no
    instruction `default.txt` is used, a missing file yields `error.txt`.
    The instruction is taken from the last user message, else the previous
    assistant message, else the system message.
  * *Multi-turn conversations*: obtained by chaining — a mock reply containing
    `use mock '<name>.<n+1>.txt'` selects the next turn (numbered mocks such as
    `hello world.1.txt`, `hello world.2.txt`). No separate chat mode.
  * *Tool invocation*: `execute tool <name> [with arguments: <text>]`, with
    `<name>` among the request's `tools`, returns one OpenAI `tool_calls`
    entry; after the tool result the normal mock response is returned.
  * *Statelessness*: a fresh model per request. This requires an xtest change
    (upstream, not in this project) so that the "tool already executed" state
    is derived from the conversation history instead of the `toolExecuted`
    field.
  * *Mocks directory*: DummyChatModel reads mocks from the classpath
    (`/llm/mocks/`). `--mocks <dir>` is handled by the launcher, which puts
    `<dir>` first on the classpath; mocks therefore live in
    `<dir>/llm/mocks/` and override xtest's bundled ones (e.g. `default.txt`).
  * Serves `POST /v1/chat/completions` and `POST /`.
  * Streaming (`"stream": true`) via SSE `chat.completion.chunk` events ending
    with `data: [DONE]`, following DummyStreamingChatModel's line-by-line
    partial responses.
  * Command-line options: `--port` (default 8080) and `--mocks`, defaulting to
    the installation's bundled examples.
* **Distribution** (`dist` domain): same assembly approach as `../uzzo-mcp` —
  `maven-assembly-plugin` with a `src/main/assembly/bin.xml` descriptor
  producing `tar.gz` and `dir` formats, laid out as `bin/` (unix launcher
  script, 0755), `config/`, `docs/`, `mocks/`, and `lib/` (runnable jar); logs go to rotating files in the
  user's data directory.
  Requires a Java 21 runtime on the target machine.
* **Examples** (`examples` domain): bundled example mocks (single, chained
  multi-turn, and tool invocation) so the installed server works out of the box.

## In-Scope Capabilities

* **server**:
  - [ ] Run as a standalone server outside the Maven test classpath
  - [ ] Answer chat completions through DummyChatModel (`use mock`, chained numbered mocks)
  - [ ] Tool invocation (`execute tool <name> [with arguments: ...]`) returning OpenAI `tool_calls`
  - [ ] Serve `POST /v1/chat/completions` (and the root path)
  - [ ] Streaming responses (SSE) via DummyStreamingChatModel when `"stream": true`
  - [ ] CLI options `--port`, `--mocks` (mocks directory put on the classpath by the launcher), `--help`, `--version`
* **dist**:
  - [ ] Maven assembly (`bin.xml`) producing `tar.gz` and `dir` distributions
  - [ ] `bin/uzzo-cheater` launcher script starting the server with Java 21
  - [x] AGPL-3.0 license file (`LICENSE`, also in the package) and source headers, aligned with xtest (done without a dedicated story)
* **examples**:
  - [ ] Bundled example mocks, used by default, demonstrating single, chained, tool, and streaming responses

## Out-of-Scope / Future Enhancements

* Native packaging (jlink/jpackage bundled JRE, GraalVM native image)
* Windows launcher script (`.bat`) and OS packages (deb, rpm, brew)
* OpenAI endpoints other than chat completions (embeddings, responses, models, images, audio)
* Other provider APIs (Anthropic, Gemini, Ollama native)
* Authentication / API-key checking
* Real or generative LLM behaviour (responses are only scripted files)
* Recording real LLM traffic into mocks
* GUI or web UI for authoring mocks
* Copying/forking xtest code or re-implementing DummyChatModel behaviour (changes go upstream)
* A dedicated chat mode (`use chat` / `start chat` of AIMockServer); use chained mocks instead
* The xtest change for stateless tool state (done in xtest, consumed here as a dependency)

## Technical Context & Infrastructure

* **Development Toolchain**: Java 21 + Maven; depends on xtest (`ste.xtest.llm` DummyChatModel / DummyStreamingChatModel on LangChain4j; WireMock, picocli)
* **Target Systems/Platforms**: Unix-like systems (Linux, macOS) with a Java 21 runtime
* **Project Reference Docs**:
  - Coding Standard: `uzz/project/coding_standard.md`
  - Development Framework: `uzz/project/development_framework.md`

### Keywords
- scope
- llm-simulator
- openai-chat-api
- mock-server
- aimockserver
- dummychatmodel
- chained-mocks
- xtest
- wiremock
- streaming
- tool-calls
- sse
- distribution
- maven-assembly
- agpl
