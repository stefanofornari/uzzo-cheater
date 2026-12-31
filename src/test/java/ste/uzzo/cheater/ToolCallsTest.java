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

import dev.langchain4j.agent.tool.Tool;
import dev.langchain4j.model.openai.OpenAiChatModel;
import dev.langchain4j.service.AiServices;
import java.net.URI;
import java.util.ArrayList;
import java.util.List;
import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;
import org.json.JSONArray;
import org.json.JSONObject;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import static org.assertj.core.api.BDDAssertions.then;

public class ToolCallsTest {

    private CheaterServer server;

    @BeforeEach
    public void before() throws Exception {
        server = new CheaterServer(0);
        server.start();
    }

    @AfterEach
    public void after() {
        server.stop();
    }

    @Test
    public void tool_call_without_arguments() throws Exception {
        final JSONObject choice = choice(request(messages(user("execute tool get_time")), "get_time"));

        then(choice.getString("finish_reason")).isEqualTo("tool_calls");
        then(choice.getJSONObject("message").isNull("content")).isTrue();

        final JSONArray calls = choice.getJSONObject("message").getJSONArray("tool_calls");
        then(calls.length()).isEqualTo(1);
        then(calls.getJSONObject(0).getString("type")).isEqualTo("function");
        then(calls.getJSONObject(0).getString("id")).isNotBlank();
        then(calls.getJSONObject(0).query("/function/name")).isEqualTo("get_time");
        then(calls.getJSONObject(0).query("/function/arguments")).isEqualTo("{}");
    }

    @Test
    public void json_object_arguments() throws Exception {
        then(arguments("execute tool weather with arguments: {\"city\": \"London\"}", "weather"))
            .isEqualTo("{\"city\": \"London\"}");
    }

    @Test
    public void plain_text_arguments() throws Exception {
        then(arguments("execute tool search with arguments: hello world", "search"))
            .isEqualTo("{\"prompt\": \"hello world\"}");
    }

    @Test
    public void tool_result_sent_back_returns_the_mock_response() throws Exception {
        // Given
        final JSONObject call = choice(request(messages(user("execute tool get_time")), "get_time"))
            .getJSONObject("message");

        // When
        final JSONObject choice = choice(request(messages(
            user("execute tool get_time"),
            call,
            new JSONObject().put("role", "tool")
                .put("tool_call_id", call.query("/tool_calls/0/id"))
                .put("content", "10:00")
        ), "get_time"));

        // Then
        then(choice.getString("finish_reason")).isEqualTo("stop");
        then(choice.getJSONObject("message").has("tool_calls")).isFalse();
        then(choice.getJSONObject("message").getString("content")).isNotBlank();
    }

    @Test
    public void tool_not_declared_returns_the_mock_response() throws Exception {
        final JSONObject choice = choice(request(messages(user("execute tool nope")), "get_time"));

        then(choice.getString("finish_reason")).isEqualTo("stop");
        then(choice.getJSONObject("message").has("tool_calls")).isFalse();
        then(choice.getJSONObject("message").getString("content"))
            .startsWith("I have tried to run:")
            .contains("\"name\": \"nope\"")
            .contains("but the tool nope is not available")
            .contains("use mock <file_path>");
    }

    @Test
    public void tool_choice_none_does_not_call_tools() throws Exception {
        final JSONObject request = request(messages(user("execute tool get_time")), "get_time").put("tool_choice", "none");

        then(choice(request).getString("finish_reason")).isEqualTo("stop");
    }

    interface Assistant {
        String chat(String message);
    }

    public static class Clock {
        final List<String> calls = new ArrayList<>();

        @Tool("returns the current time")
        public String getTime() {
            calls.add("getTime");
            return "10:00";
        }
    }

    @Test
    public void agent_tool_loop_with_openai_client() {
        // Given
        final Clock clock = new Clock();
        final Assistant assistant = AiServices.builder(Assistant.class)
            .chatModel(OpenAiChatModel.builder()
                .baseUrl("http://localhost:" + server.port() + "/v1")
                .apiKey("none")
                .modelName("test")
                .build())
            .tools(clock)
            .build();

        // When
        final String answer = assistant.chat("execute tool getTime");

        // Then
        then(clock.calls).containsExactly("getTime");
        then(answer).isNotBlank();
    }

    // --------------------------------------------------------------------------

    private String arguments(final String instruction, final String tool) throws Exception {
        return (String) choice(request(messages(user(instruction)), tool))
            .query("/message/tool_calls/0/function/arguments");
    }

    private static JSONObject user(final String content) {
        return new JSONObject().put("role", "user").put("content", content);
    }

    private static JSONArray messages(final JSONObject... messages) {
        return new JSONArray(messages);
    }

    private static JSONObject request(final JSONArray messages, final String tool) {
        return new JSONObject()
            .put("messages", messages)
            .put("tools", new JSONArray().put(new JSONObject()
                .put("type", "function")
                .put("function", new JSONObject()
                    .put("name", tool)
                    .put("description", "a test tool")
                    .put("parameters", new JSONObject().put("type", "object").put("properties", new JSONObject())))));
    }

    private JSONObject choice(final JSONObject request) throws Exception {
        final HttpResponse<String> response = HttpClient.newHttpClient().send(
            HttpRequest.newBuilder(URI.create("http://localhost:" + server.port() + "/v1/chat/completions"))
                .header("Content-Type", "application/json")
                .POST(HttpRequest.BodyPublishers.ofString(request.toString()))
                .build(),
            HttpResponse.BodyHandlers.ofString()
        );
        then(response.statusCode()).as(response.body()).isEqualTo(200);
        return (JSONObject) new JSONObject(response.body()).query("/choices/0");
    }
}
