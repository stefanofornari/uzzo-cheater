/*
 * uzzo-cheater
 * Copyright (C) 2026 Stefano Fornari
 *
 * This program is free software; you can redistribute it and/or modify it under
 * the terms of the GNU Affero General Public License version 3 as published by
 * the Free Software Foundation with the addition of the following permission
 * added to Section 15 as permitted in Section 7(a): FOR ANY PART OF THE COVERED
 * WORK IN WHICH THE COPYRIGHT IS OWNED BY Stefano Fornari, Stefano Fornari
 * DISCLAIMS THE WARRANTY OF NON INFRINGEMENT OF THIRD PARTY RIGHTS.
 *
 * This program is distributed in the hope that it will be useful, but WITHOUT
 * ANY WARRANTY; without even the implied warranty of MERCHANTABILITY or FITNESS
 * FOR A PARTICULAR PURPOSE. See the GNU General Public License for more
 * details.
 *
 * You should have received a copy of the GNU Affero General Public License
 * along with this program; if not, see http://www.gnu.org/licenses or write to
 * the Free Software Foundation, Inc., 51 Franklin Street, Fifth Floor, Boston,
 * MA 02110-1301 USA.
 */
package ste.uzzo.cheater;

import java.net.ServerSocket;
import java.net.Socket;
import java.net.URI;
import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;
import java.util.concurrent.TimeUnit;
import org.json.JSONArray;
import org.json.JSONObject;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;
import static org.assertj.core.api.BDDAssertions.then;

/**
 * Runs the examples documented in docs/README.md against the installed
 * distribution started with no --mocks option.
 */
public class ExamplesIT {

    private static final Path DIST = Path.of("target", "uzzo-cheater-" + System.getProperty("project.version", "0.0.0")).toAbsolutePath();
    private static final Path EXAMPLES = DIST.resolve("mocks/llm/mocks");

    @TempDir
    Path cwd;

    private Process process;
    private int port;
    private String tool = "get_time";

    @AfterEach
    public void after() throws Exception {
        if (process != null) {
            process.destroy();
            process.waitFor(10, TimeUnit.SECONDS);
        }
    }

    @Test
    public void mock_example() throws Exception {
        start();

        then(content(chat(messages(user("use mock hello.txt")), false)))
            .isEqualTo(Files.readString(EXAMPLES.resolve("hello.txt")));
    }

    @Test
    public void chained_example() throws Exception {
        chained(false);
    }

    @Test
    public void chained_example_streamed() throws Exception {
        chained(true);
    }

    @Test
    public void tool_example() throws Exception {
        toolExample("time.txt", "get_time", "execute tool get_time", "{}", "10:00");
    }

    @Test
    public void weather_tool_example() throws Exception {
        toolExample(
            "weather.txt", "get_weather",
            "What's the weather like in Rome? execute tool get_weather with arguments: {\"city\": \"Rome\", \"unit\": \"celsius\"}",
            "{\"city\": \"Rome\", \"unit\": \"celsius\"}",
            "{\"temperature\": 18, \"conditions\": \"sunny\", \"humidity\": 55, \"wind_kmh\": 12}"
        );
    }

    @Test
    public void order_status_tool_example() throws Exception {
        toolExample(
            "order status.txt", "get_order_status",
            "Where is my order A-1001? execute tool get_order_status with arguments: {\"order_id\": \"A-1001\"}",
            "{\"order_id\": \"A-1001\"}",
            "{\"status\": \"shipped\", \"carrier\": \"DHL\", \"tracking\": \"JD014600006281\", \"eta\": \"2027-01-04\"}"
        );
    }

    @Test
    public void default_mock_documents_uzzo_cheater() throws Exception {
        start();

        then(content(chat(messages(user("hello")), false)))
            .contains("use mock", "execute tool", "--mocks")
            .doesNotContain("src/test/resources");
    }

    @Test
    public void custom_mocks_directory_hides_the_examples() throws Exception {
        Files.createDirectories(cwd.resolve("m/llm/mocks"));

        start("--mocks", "m");

        then(content(chat(messages(user("use mock hello.txt")), false))).contains("hello.txt").contains("not found");
    }

    // --------------------------------------------------------------------------

    /**
     * Turn 1 asks for the tool with the given arguments, turn 2 (with the tool
     * result) gets the mock selected by the system message.
     */
    private void toolExample(
        final String mock, final String tool, final String prompt, final String arguments, final String result
    ) throws Exception {
        start();
        tool(tool);

        final JSONArray messages = messages(
            new JSONObject().put("role", "system").put("content", "use mock '" + mock + "'"),
            user(prompt)
        );
        final JSONObject call = (JSONObject) chat(messages, false).query("/choices/0/message");
        then(call.query("/tool_calls/0/function/name")).isEqualTo(tool);
        then(call.query("/tool_calls/0/function/arguments")).isEqualTo(arguments);

        messages.put(call).put(new JSONObject()
            .put("role", "tool").put("tool_call_id", call.query("/tool_calls/0/id")).put("content", result));
        then(content(chat(messages, false))).isEqualTo(Files.readString(EXAMPLES.resolve(mock)));
    }

    private void chained(final boolean stream) throws Exception {
        start();

        final JSONArray messages = messages(user("use mock conversation.1.txt"));
        for (int turn = 1; turn <= 3; ++turn) {
            final String answer = content(chat(messages, stream));
            then(answer).as("turn " + turn).isEqualTo(expected("conversation." + turn + ".txt", stream));
            messages.put(new JSONObject().put("role", "assistant").put("content", answer)).put(user("go on"));
        }
    }

    /**
     * What a mock looks like once received: streaming drops the line breaks
     * (see server/US-000005).
     */
    private static String expected(final String mock, final boolean stream) throws Exception {
        final String text = Files.readString(EXAMPLES.resolve(mock));
        if (!stream) {
            return text;
        }
        final StringBuilder joined = new StringBuilder();
        for (String line : text.split("\n")) {
            joined.append(line.isEmpty() ? "\n" : line);
        }
        return joined.toString();
    }

    private void start(final String... args) throws Exception {
        try (ServerSocket s = new ServerSocket(0)) {
            port = s.getLocalPort();
        }
        final List<String> command = new ArrayList<>(List.of("/bin/bash", DIST.resolve("bin/uzzo-cheater").toString(), "--port", String.valueOf(port)));
        command.addAll(List.of(args));
        final ProcessBuilder builder = new ProcessBuilder(command).directory(cwd.toFile())
            .redirectOutput(cwd.resolve("out.log").toFile())
            .redirectError(cwd.resolve("err.log").toFile());
        // logs in a temporary data directory, not in the one of the user
        builder.environment().put("XDG_DATA_HOME", cwd.resolve("data").toString());
        process = builder.start();
        for (int i = 0; i < 100; ++i) {
            try (Socket s = new Socket("localhost", port)) {
                return;
            } catch (Exception x) {
                Thread.sleep(100);
            }
        }
        throw new IllegalStateException("uzzo-cheater did not start");
    }

    private void tool(final String name) {
        tool = name;
    }

    private static JSONObject user(final String content) {
        return new JSONObject().put("role", "user").put("content", content);
    }

    private static JSONArray messages(final JSONObject... messages) {
        return new JSONArray(messages);
    }

    private JSONObject chat(final JSONArray messages, final boolean stream) throws Exception {
        final JSONObject request = new JSONObject().put("messages", messages).put("stream", stream).put("tools",
            new JSONArray().put(new JSONObject().put("type", "function").put("function", new JSONObject().put("name", tool))));
        final HttpResponse<String> response = HttpClient.newHttpClient().send(
            HttpRequest.newBuilder(URI.create("http://localhost:" + port + "/v1/chat/completions"))
                .POST(HttpRequest.BodyPublishers.ofString(request.toString()))
                .build(),
            HttpResponse.BodyHandlers.ofString()
        );
        then(response.statusCode()).as(response.body()).isEqualTo(200);
        if (!stream) {
            return new JSONObject(response.body());
        }
        // reassemble the stream into a chat.completion
        final StringBuilder content = new StringBuilder();
        for (String line : response.body().split("\n")) {
            if (line.startsWith("data: {")) {
                final Object delta = new JSONObject(line.substring(6)).query("/choices/0/delta/content");
                if (delta instanceof String s) {
                    content.append(s);
                }
            }
        }
        return new JSONObject().put("choices", new JSONArray().put(new JSONObject()
            .put("message", new JSONObject().put("role", "assistant").put("content", content.toString()))));
    }

    private static String content(final JSONObject completion) {
        return (String) completion.query("/choices/0/message/content");
    }
}
