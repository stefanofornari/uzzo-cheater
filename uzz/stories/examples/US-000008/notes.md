# examples/US-000008 — Notes

## Decisions
- Examples live in `src/main/dist/mocks/llm/mocks/`, packaged as `mocks/llm/mocks/`, the launcher's
  default mocks directory; `--mocks <dir>` replaces them entirely (they are not merged).
- Files: `hello.txt` (single mock), `conversation.1.txt` -> `.2` -> `.3` (chained: each ends with
  `use mock '<next>'`), `time.txt`, `weather.txt`, `order status.txt` (tool examples; the last two with JSON arguments and a realistic answer), plus uzzo-cheater's own `default.txt` and
  `error.txt`, which override xtest's (those point to `src/test/resources/mocks`); `error.txt` keeps
  the `{error}` placeholder.
- Tool example: after the tool result, DummyChatModel takes the instruction from the system message
  (the last message is the tool result, the one before is the tool call without text), so the
  follow-up mock is selected with a system message `use mock time.txt`.
- Streaming has no dedicated example: any example works with `"stream": true`; the streamed text
  has no line breaks (server/US-000005).
- `docs/README.md` lists the examples and how to run them; `ExamplesIT` (failsafe) runs each one
  against the installed distribution, with the chained conversation also streamed.
