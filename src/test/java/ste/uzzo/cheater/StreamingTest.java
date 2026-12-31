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

import dev.langchain4j.data.message.UserMessage;
import dev.langchain4j.model.chat.request.ChatRequest;
import dev.langchain4j.model.chat.response.ChatResponse;
import dev.langchain4j.model.chat.response.StreamingChatResponseHandler;
import dev.langchain4j.model.openai.OpenAiStreamingChatModel;
import dev.langchain4j.agent.tool.Tool;
import dev.langchain4j.service.AiServices;
import dev.langchain4j.service.TokenStream;
import java.net.URI;
import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;
import java.util.ArrayList;
import java.util.List;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.TimeUnit;
import org.json.JSONArray;
import org.json.JSONObject;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import ste.xtest.llm.DummyStreamingChatModel;
import static org.assertj.core.api.BDDAssertions.then;

public class StreamingTest {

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
    public void streamed_mock_response() throws Exception {
        // When
        final HttpResponse<String> response = post(request("use mock lines.txt"));

        // Then
        then(response.statusCode()).isEqualTo(200);
        then(response.headers().firstValue("Content-Type")).hasValue("text/event-stream");
        then(response.body()).endsWith("data: [DONE]\n\n");

        final List<JSONObject> chunks = chunks(response.body());
        then(chunks).allSatisfy(c -> then(c.getString("object")).isEqualTo("chat.completion.chunk"));
        then(chunks.get(0).query("/choices/0/delta/role")).isEqualTo("assistant");
        then(contents(chunks)).containsExactlyElementsOf(partials("use mock lines.txt"));
        then(chunks.get(chunks.size() - 1).query("/choices/0/finish_reason")).isEqualTo("stop");
        then(chunks).extracting(c -> c.getString("id")).containsOnly(chunks.get(0).getString("id"));
    }

    @Test
    public void streamed_tool_call() throws Exception {
        // Given
        final JSONObject request = request("execute tool get_time").put("tools", new JSONArray().put(
            new JSONObject().put("type", "function").put("function", new JSONObject().put("name", "get_time"))
        ));

        // When
        final List<JSONObject> chunks = chunks(post(request).body());

        // Then
        final JSONObject call = chunks.stream()
            .filter(c -> c.query("/choices/0/delta/tool_calls") != null)
            .findFirst().orElseThrow();
        then(call.query("/choices/0/delta/tool_calls/0/index")).isEqualTo(0);
        then(call.query("/choices/0/delta/tool_calls/0/function/name")).isEqualTo("get_time");
        then(call.query("/choices/0/delta/tool_calls/0/function/arguments")).isEqualTo("{}");
        then(chunks.get(chunks.size() - 1).query("/choices/0/finish_reason")).isEqualTo("tool_calls");
    }

    @Test
    public void malformed_streaming_request_is_a_bad_request() throws Exception {
        final HttpResponse<String> response = post(new JSONObject().put("stream", true));

        then(response.statusCode()).isEqualTo(400);
        then(response.headers().firstValue("Content-Type")).hasValue("application/json");
    }

    @Test
    public void openai_streaming_client() throws Exception {
        // Given
        final OpenAiStreamingChatModel model = OpenAiStreamingChatModel.builder()
            .baseUrl("http://localhost:" + server.port() + "/v1")
            .apiKey("none")
            .modelName("test")
            .build();
        final List<String> partials = new ArrayList<>();
        final CompletableFuture<ChatResponse> done = new CompletableFuture<>();

        // When
        model.chat("use mock lines.txt", new StreamingChatResponseHandler() {
            @Override
            public void onPartialResponse(final String partial) {
                partials.add(partial);
            }

            @Override
            public void onCompleteResponse(final ChatResponse response) {
                done.complete(response);
            }

            @Override
            public void onError(final Throwable error) {
                done.completeExceptionally(error);
            }
        });

        // Then
        then(done.get(10, TimeUnit.SECONDS).aiMessage().text()).isEqualTo(String.join("", partials("use mock lines.txt")));
        then(partials).containsExactlyElementsOf(partials("use mock lines.txt"));
    }

    interface Assistant {
        TokenStream chat(String message);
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
    public void streaming_agent_tool_loop() throws Exception {
        // Given
        final Clock clock = new Clock();
        final Assistant assistant = AiServices.builder(Assistant.class)
            .streamingChatModel(OpenAiStreamingChatModel.builder()
                .baseUrl("http://localhost:" + server.port() + "/v1")
                .apiKey("none")
                .modelName("test")
                .build())
            .tools(clock)
            .build();
        final CompletableFuture<ChatResponse> done = new CompletableFuture<>();

        // When
        assistant.chat("execute tool getTime")
            .onPartialResponse(p -> {})
            .onCompleteResponse(done::complete)
            .onError(done::completeExceptionally)
            .start();

        // Then
        then(done.get(10, TimeUnit.SECONDS).aiMessage().text()).isNotBlank();
        then(clock.calls).containsExactly("getTime");
    }

    // --------------------------------------------------------------------------

    /**
     * The partial responses DummyStreamingChatModel gives for the instruction.
     */
    private static List<String> partials(final String instruction) {
        final List<String> partials = new ArrayList<>();
        new DummyStreamingChatModel().chat(
            ChatRequest.builder().messages(UserMessage.from(instruction)).build(),
            new StreamingChatResponseHandler() {
                @Override
                public void onPartialResponse(final String partial) {
                    partials.add(partial);
                }

                @Override
                public void onCompleteResponse(final ChatResponse response) {
                }

                @Override
                public void onError(final Throwable error) {
                }
            }
        );
        return partials;
    }

    private static JSONObject request(final String content) {
        return new JSONObject()
            .put("stream", true)
            .put("messages", new JSONArray().put(new JSONObject().put("role", "user").put("content", content)));
    }

    private static List<JSONObject> chunks(final String body) {
        final List<JSONObject> chunks = new ArrayList<>();
        for (String line : body.split("\n")) {
            if (line.startsWith("data: ") && !line.equals("data: [DONE]")) {
                chunks.add(new JSONObject(line.substring("data: ".length())));
            }
        }
        return chunks;
    }

    private static List<String> contents(final List<JSONObject> chunks) {
        final List<String> contents = new ArrayList<>();
        for (JSONObject chunk : chunks) {
            final Object content = chunk.query("/choices/0/delta/content");
            if (content instanceof String s && !s.isEmpty()) {
                contents.add(s);
            }
        }
        return contents;
    }

    private HttpResponse<String> post(final JSONObject request) throws Exception {
        return HttpClient.newHttpClient().send(
            HttpRequest.newBuilder(URI.create("http://localhost:" + server.port() + "/v1/chat/completions"))
                .header("Content-Type", "application/json")
                .POST(HttpRequest.BodyPublishers.ofString(request.toString()))
                .build(),
            HttpResponse.BodyHandlers.ofString()
        );
    }
}
