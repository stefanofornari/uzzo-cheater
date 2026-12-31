# server/US-000004 — Notes

## Decisions
- `ChatCompletionsHandler` stays on the `/` context (which receives every path) and accepts exactly
  `/` and `/v1/chat/completions`; any other path is 404 with an OpenAI error object
  (`unsupported endpoint <path>`). The path is checked before the method, so `GET /v1/models` is 404,
  `GET /v1/chat/completions` is 405.
- Compatibility is checked with a real client: `langchain4j-open-ai` (test scope, same LangChain4j
  version) with base URL `http://localhost:<port>/v1`.

## Outcome
- The standard-path and client scenarios passed as soon as they were written, because the root
  context already served every path; the 404 scenario drove the path check.
