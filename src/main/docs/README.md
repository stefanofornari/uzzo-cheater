# uzzo-cheater v${project.version}

An LLM simulator that can interact with an agent via the OpenAI chat API.

## Run

    bin/uzzo-cheater [--port <port>] [--mocks <dir>]

- `--port`: TCP port to listen to (default 8080)
- `--mocks`: directory with the mocks in `<dir>/llm/mocks/` (default: `mocks` of this installation)
- `--help`, `--version`

Point an OpenAI-compatible client to `http://localhost:<port>/v1`.

## Instructions

- `use mock <file>`: answer with the content of `<file>`
- `execute tool <name> [with arguments: <text>]`: ask the agent to call a tool
- `"stream": true` in the request: answer with server-sent events

## Examples

Bundled in `mocks/llm/mocks/`, the default mocks directory (`--mocks <dir>` replaces them):

| Example | Send | You get |
|---------|------|---------|
| Single mock | `use mock hello.txt` | the content of `hello.txt` |
| Multi-turn conversation | `use mock conversation.1.txt`, then any messages without an instruction | `conversation.1.txt`, `conversation.2.txt`, `conversation.3.txt`: each mock ends with the `use mock` of the next turn |
| Tool call | system message `use mock time.txt`, user message `execute tool get_time`, with a `get_time` tool in `tools` | a `get_time` tool call; after the tool result, the content of `time.txt` |
| Weather tool | system `use mock weather.txt`, user `execute tool get_weather with arguments: {"city": "Rome", "unit": "celsius"}`, with `get_weather` in `tools` | a `get_weather` call with those arguments; after the result, `weather.txt` |
| Order tool | system `use mock 'order status.txt'`, user `execute tool get_order_status with arguments: {"order_id": "A-1001"}`, with `get_order_status` in `tools` | a `get_order_status` call; after the result, `order status.txt` |
| Streaming | any of the above with `"stream": true` | the same answers as server-sent events (one chunk per line) |
| No instruction | any message | `default.txt`, a summary of the instructions |

`default.txt` and `error.txt` (missing mock) can be replaced in your own mocks directory.

For example:

    curl http://localhost:8080/v1/chat/completions \
      -d '{"messages": [{"role": "user", "content": "use mock hello.txt"}]}'

Requires Java 21 or later. License: GNU Affero General Public License version 3.
