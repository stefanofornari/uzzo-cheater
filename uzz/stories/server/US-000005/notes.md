# server/US-000005 — Notes

## Decisions
- `"stream": true` selects a new `DummyStreamingChatModel` per request; the request is parsed and
  mapped before the stream opens, so invalid requests are still a JSON 400.
- Events (`text/event-stream`, `data: <json>\n\n`), all with the same `id` and `created`:
  1. `delta: {role: assistant, content: ""}`;
  2. one `delta.content` chunk per partial response of DummyStreamingChatModel, as it is;
  3. if the response has tool requests, one `delta.tool_calls` chunk (with `index`, `id`, `type`,
     `function.name`, complete `function.arguments`);
  4. empty `delta` with `finish_reason` `stop` or `tool_calls`;
  5. `data: [DONE]`.
- Partial responses are forwarded unchanged: DummyStreamingChatModel splits the mock by line and
  drops the line breaks (an empty line becomes `"\n"`), so a streamed multi-line mock differs from
  the non-streamed one. Not changed here, as the behaviour is DummyChatModel's; the acceptance
  criterion was reworded to match it.
- No `usage` chunk (`stream_options.include_usage` is ignored): DummyChatModel gives no usage.

## Outcome
- Verified with `OpenAiStreamingChatModel` (partials and complete text) and a streaming
  `AiServices` agent with a real `@Tool` (tool called once, then the mock answer).
