# server/US-000009 — Notes

## Decisions
- `tools` (type `function`) are mapped to `ToolSpecification`s with name and description only:
  DummyChatModel matches on the name, so `parameters` are not translated. A tool without a function
  name is a 400.
- `tool_choice`: `"none"` -> `ToolChoice.NONE`, `"required"` or a specific function object ->
  `REQUIRED`, anything else (absent, `"auto"`) -> `AUTO`; set on the per-request `DummyChatModel`.
  A specific function choice is not enforced: DummyChatModel picks the tool from the instruction.
- Response with tool requests: `content: null`, `tool_calls` with `type: function` and the id,
  name and arguments given by DummyChatModel, `finish_reason: "tool_calls"`.
- The tool call id is DummyChatModel's fixed id; clients only need it to match the `tool_call_id` of
  the result, which it does.

- Undeclared tool (xtest 3.14.2, DummyChatModel): `execute tool <name>` with no matching tool
  answers "I have tried to run:", the OpenAI `tool_calls` entry as JSON, "but the tool <name> is not
  available.", and the help (`default.txt`, so the bundled one in the installation); an explicit
  `use mock` in the same instruction still wins.

## Outcome
- Verified end to end with a LangChain4j `AiServices` agent, a real `@Tool`, and `OpenAiChatModel`
  pointed at the server: the tool is called once and the agent gets the mock answer.
- Relies on xtest 3.14.2 (tool state from history), as each request gets a new model.
