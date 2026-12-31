# server/US-000002 — Notes

## Plan
- `ste.uzzo.cheater.ChatCompletionsHandler` (`HttpHandler`), registered by `CheaterServer` on `POST /`
  (US-000004 adds `/v1/chat/completions` and the 404s for other paths).
- `ste.uzzo.cheater.OpenAiMapper`: OpenAI request JSON -> LangChain4j `ChatRequest`
  (`system` -> `SystemMessage`, `user` -> `UserMessage` from a string or the text parts of a content
  array, `assistant` -> `AiMessage` with text and `tool_calls` -> `ToolExecutionRequest`s, `tool` ->
  `ToolExecutionResultMessage`), and `ChatResponse` -> `chat.completion` JSON.
- A new `DummyChatModel` per request: no state is shared between conversations.
- JSON with `org.json` (`JSONObject`), not Jackson; Jackson stays on the classpath only as a LangChain4j internal.

## Decisions
- Response: `id` `chatcmpl-<uuid>`, `object` `chat.completion`, `created` (epoch seconds), `model`
  echoed from the request (`uzzo-cheater` if absent), one choice with `finish_reason` `stop`, usage
  all zeros (DummyChatModel gives no token usage by default).
- Errors follow the OpenAI error object `{"error": {"message", "type": "invalid_request_error"}}`:
  400 for a body that is not JSON or has no `messages` array, or an unknown role; 405 for non-POST.
- `tools` are not mapped yet (server/US-000009); tool-related roles are mapped so chained
  conversations with tool history do not fail.
- `developer` role (newer OpenAI clients) is mapped like `system`; a content array keeps only its
  `text` parts, joined by newlines.

## Outcome
- The mapper was written complete with the first test, so the later scenarios passed at once
  rather than red-first; each acceptance scenario still has its own test.
- Verified manually: with `/tmp/m` first on the classpath, `use mock x.txt` returned
  `/tmp/m/llm/mocks/x.txt`, confirming the classpath approach for the launcher (dist/US-000006).
- LangChain4j (1.26.0, newer than xtest's 1.20.2) and org.json (20261213) are declared in the pom;
  xtest's `android-json` (through jsonassert) is excluded because it shadows the real `org.json` classes.
