# uzzo-cheater

An LLM simulator that can interact with an agent via the OpenAI chat API.

uzzo-cheater is a standalone server speaking the OpenAI chat completions API
(`POST /v1/chat/completions`). Instead of a real model, it answers with scripted
mock files, driven by instructions in the messages, so that LLM agents can be
tested deterministically. The simulated behaviour is the one of xtest's
`DummyChatModel` (`ste.xtest.llm`).

## Requirements

- Java 21 or later
- Maven 3.9 or later (to build)

## Build

    mvn package

This creates the distribution in `target/`, both as an archive
(`uzzo-cheater-0.0.0.tar.gz`) and as an unpacked directory
(`uzzo-cheater-0.0.0/`). `mvn verify` also runs the integration tests against it.

To install it elsewhere, unpack the archive in a directory of your choice:

    mkdir -p ~/uzzo-cheater
    tar xzf target/uzzo-cheater-0.0.0.tar.gz -C ~/uzzo-cheater

## Start

    target/uzzo-cheater-0.0.0/bin/uzzo-cheater

It prints the URLs to configure in an agent and runs until stopped with Ctrl+C:

    uzzo-cheater listening on port 8080, mocks .../mocks
      base URL: http://localhost:8080/v1
      chat URL: http://localhost:8080/v1/chat/completions

Use the base URL for OpenAI-compatible clients (they append
`/chat/completions`), the chat URL for tools that want the full endpoint.

Options:

| Option | Description |
|--------|-------------|
| `--port <port>` | TCP port to listen to (default 8080) |
| `--mocks <dir>` | mocks directory, with the mock files in `<dir>/llm/mocks/` (default: the bundled examples in `mocks/` of the installation) |
| `-h`, `--help` | print the usage and exit |
| `-V`, `--version` | print the version and exit |

### Logging

Each request (path, model, stream, tool choice, status) and the activity of
the simulated model (messages, declared tools, tool calls, answers) are logged
to the console and to rotating files in the data directory of the user:
`~/.local/share/uzzo-cheater/logs/uzzo-cheater.<n>.log` on Linux
(`$XDG_DATA_HOME/uzzo-cheater/logs/` when set), `uzzo-cheater.0.log` being the
current one, up to 5 files of 1 MB.

The configuration is `config/logging.properties` of the installation (standard
`java.util.logging`, files by lazyjava's `FileLogHandler`): set a level to
`WARNING` to mute a logger, or change the folder, size and number of files.

`JAVA_HOME` selects the JVM (otherwise `java` from the `PATH`); extra JVM options
can be given in `JAVA_OPTS` or in `config/uzzo-cheater.conf`.

## Try the examples

With uzzo-cheater started with no options, in another terminal:

1. A single mock: the answer is the content of `mocks/llm/mocks/hello.txt`.

       curl http://localhost:8080/v1/chat/completions \
         -d '{"messages": [{"role": "user", "content": "use mock hello.txt"}]}'

2. No instruction: the answer is `default.txt`, a summary of the instructions.

       curl http://localhost:8080/v1/chat/completions \
         -d '{"messages": [{"role": "user", "content": "hello"}]}'

3. A multi-turn conversation: each mock ends with the `use mock` of the next
   turn, so a message without an instruction gets the next answer. Send the
   first turn, then the history with a new message:

       curl http://localhost:8080/v1/chat/completions \
         -d '{"messages": [{"role": "user", "content": "use mock conversation.1.txt"}]}'

       curl http://localhost:8080/v1/chat/completions \
         -d '{"messages": [
               {"role": "user", "content": "use mock conversation.1.txt"},
               {"role": "assistant", "content": "... the previous answer ... use mock '\''conversation.2.txt'\''"},
               {"role": "user", "content": "go on"}
             ]}'

4. A tool call: the answer asks to call `get_time`; once the tool result is sent
   back, the answer is `time.txt`, selected by the system message.

       curl http://localhost:8080/v1/chat/completions \
         -d '{"messages": [
               {"role": "system", "content": "use mock time.txt"},
               {"role": "user", "content": "execute tool get_time"}
             ],
             "tools": [{"type": "function", "function": {"name": "get_time"}}]}'

       curl http://localhost:8080/v1/chat/completions \
         -d '{"messages": [
               {"role": "system", "content": "use mock time.txt"},
               {"role": "user", "content": "execute tool get_time"},
               {"role": "assistant", "content": null, "tool_calls": [{"id": "XKSdkL2PU", "type": "function", "function": {"name": "get_time", "arguments": "{}"}}]},
               {"role": "tool", "tool_call_id": "XKSdkL2PU", "content": "10:00"}
             ],
             "tools": [{"type": "function", "function": {"name": "get_time"}}]}'

5. Realistic tool calls with arguments, in the same way (system message to
   select the answer, the tool declared in `tools`):

   | System message | User message | Tool call | Answer after the tool result |
   |----------------|--------------|-----------|------------------------------|
   | `use mock weather.txt` | `What's the weather like in Rome? execute tool get_weather with arguments: {"city": "Rome", "unit": "celsius"}` | `get_weather` with `{"city": "Rome", "unit": "celsius"}` | `weather.txt`: today's weather in Rome |
   | `use mock 'order status.txt'` | `Where is my order A-1001? execute tool get_order_status with arguments: {"order_id": "A-1001"}` | `get_order_status` with `{"order_id": "A-1001"}` | `order status.txt`: the order has shipped, with carrier and tracking number |

   The answer does not depend on what the tool returns: it is the mock.

6. Streaming: add `"stream": true` to any request to get server-sent events.

       curl -N http://localhost:8080/v1/chat/completions \
         -d '{"stream": true, "messages": [{"role": "user", "content": "use mock hello.txt"}]}'

### More prompts out of the box

The mocks of xtest (in `lib/xtest-*.jar`) are also available, after the ones
of the mocks directory. Some prompts that work out of the box:

| Prompt | Answer |
|--------|--------|
| `use mock 'hello world.txt'` | `hello world` |
| `use mock 'create calculator.txt'` | a long, realistic answer: the plan to create a Java Swing calculator with Maven |
| `use mock 'empty lines.txt'` | three lines with an empty one in the middle, handy to check line handling and streaming |
| `use mock 'hello world.1.txt'`, then any message | a two-turn conversation: `use mock 'hello world.2.txt'`, then `Hello Alice!` |

### From an OpenAI client

Point any OpenAI-compatible client to `http://localhost:8080/v1` (the API key
is not checked). For example, with LangChain4j:

```java
ChatModel model = OpenAiChatModel.builder()
    .baseUrl("http://localhost:8080/v1")
    .apiKey("none")
    .modelName("uzzo-cheater")
    .build();

System.out.println(model.chat("use mock hello.txt"));
```

## Instructions

| Instruction | Answer |
|-------------|--------|
| `use mock <file>` (quote names with spaces: `use mock 'my file.txt'`) | the content of `<file>`; `error.txt` if it does not exist |
| `execute tool <name> [with arguments: <text>]` | a call to the tool `<name>` declared in `tools`, with `<text>` as arguments if it is a JSON object, `{"prompt": "<text>"}` otherwise; after the tool result, the regular mock answer |
| `execute tool <name>` with a tool not declared in `tools` | `I have tried to run:` with the tool call as OpenAI JSON, then the help (`default.txt`) |
| none | `default.txt` |

The instruction is taken from the last user message, else from the previous
assistant message, else from the system message. After a tool result, if that
instruction asks for no mock, the mock of the latest user message is used: a
single message such as
``execute tool ShellTool with arguments: {"arguments": "ls"} (`use mock weather.txt`)``
drives both the tool call and the answer.

## Your own mocks

Create a directory with the mock files in `llm/mocks/` and start with it:

    mkdir -p my-mocks/llm/mocks
    echo "Hi, this is my mock" > my-mocks/llm/mocks/mine.txt
    target/uzzo-cheater-0.0.0/bin/uzzo-cheater --mocks my-mocks

`--mocks` replaces the bundled examples; add your own `default.txt` and
`error.txt` to change those answers too.

## License

GNU Affero General Public License version 3, see [LICENSE](LICENSE).
