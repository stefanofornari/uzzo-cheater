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

import java.net.URI;
import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;
import dev.langchain4j.model.openai.OpenAiChatModel;
import java.util.ArrayList;
import java.util.List;
import java.util.logging.Handler;
import java.util.logging.LogRecord;
import java.util.logging.Logger;
import org.json.JSONObject;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import static org.assertj.core.api.BDDAssertions.then;

public class ChatCompletionsTest {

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
    public void use_mock_returns_the_mock_content_as_chat_completion() throws Exception {
        final HttpResponse<String> response = post(
            "{\"model\": \"test\", \"messages\": [{\"role\": \"user\", \"content\": \"use mock hello.txt\"}]}"
        );

        then(response.statusCode()).isEqualTo(200);
        then(response.headers().firstValue("Content-Type")).hasValue("application/json");

        final JSONObject body = new JSONObject(response.body());
        then(body.getString("object")).isEqualTo("chat.completion");
        then(body.getString("id")).startsWith("chatcmpl-");
        then(body.getString("model")).isEqualTo("test");
        then(body.query("/choices/0/message/role")).isEqualTo("assistant");
        then(body.query("/choices/0/finish_reason")).isEqualTo("stop");
        then(content(response)).isEqualTo("hello from uzzo-cheater\n");
    }

    @Test
    public void each_request_is_logged_with_path_model_stream_tool_choice_and_status() throws Exception {
        // Given
        final List<String> logs = new ArrayList<>();
        final Logger logger = Logger.getLogger(ChatCompletionsHandler.class.getName());
        final Handler handler = new Handler() {
            @Override
            public void publish(final LogRecord r) {
                logs.add(r.getMessage());
            }

            @Override
            public void flush() {
            }

            @Override
            public void close() {
            }
        };
        logger.addHandler(handler);
        try {
            // When
            post("/v1/chat/completions", "{\"model\": \"test\", \"messages\": [{\"role\": \"user\", \"content\": \"hi\"}]}");

            // Then
            then(logs).containsExactly(
                "> POST /v1/chat/completions model=test stream=false tool_choice=auto",
                "< status=200"
            );
        } finally {
            logger.removeHandler(handler);
        }
    }

    @Test
    public void quoted_mock_name_with_spaces() throws Exception {
        then(content(post(user("use mock 'hello world.txt'")))).isEqualTo("hello world\n");
    }

    @Test
    public void chained_mocks_drive_a_multi_turn_conversation() throws Exception {
        // Given: the first turn
        final String first = content(post(user("use mock talk.1.txt")));
        then(first).startsWith("first turn");

        // When: the history plus a message with no instruction
        final String second = content(post(
            "{\"messages\": ["
            + "{\"role\": \"user\", \"content\": \"use mock talk.1.txt\"},"
            + "{\"role\": \"assistant\", \"content\": " + JSONObject.quote(first) + "},"
            + "{\"role\": \"user\", \"content\": \"go on\"}"
            + "]}"
        ));

        // Then
        then(second).isEqualTo("second turn\n");
    }

    @Test
    public void no_instruction_returns_the_default_mock() throws Exception {
        then(content(post(user("hello")))).contains("use mock <file_path>").doesNotContain("Oops!");
    }

    @Test
    public void missing_mock_returns_the_error_mock() throws Exception {
        then(content(post(user("use mock missing.txt")))).startsWith("Oops!").contains("missing.txt");
    }

    @Test
    public void instruction_in_system_message() throws Exception {
        then(content(post(
            "{\"messages\": [{\"role\": \"system\", \"content\": \"use mock hello.txt\"},"
            + "{\"role\": \"user\", \"content\": \"hi\"}]}"
        ))).isEqualTo("hello from uzzo-cheater\n");
    }

    @Test
    public void content_given_as_parts() throws Exception {
        then(content(post(
            "{\"messages\": [{\"role\": \"user\", \"content\": [{\"type\": \"text\", \"text\": \"use mock hello.txt\"}]}]}"
        ))).isEqualTo("hello from uzzo-cheater\n");
    }

    @Test
    public void model_defaults_to_uzzo_cheater() throws Exception {
        then(new JSONObject(post(user("hello")).body()).getString("model")).isEqualTo("uzzo-cheater");
    }

    @Test
    public void history_with_tool_call_and_result_is_accepted() throws Exception {
        final HttpResponse<String> response = post(
            "{\"messages\": ["
            + "{\"role\": \"user\", \"content\": \"use mock hello.txt\"},"
            + "{\"role\": \"assistant\", \"content\": null, \"tool_calls\": [{\"id\": \"c1\", \"type\": \"function\","
            + " \"function\": {\"name\": \"get_time\", \"arguments\": \"{}\"}}]},"
            + "{\"role\": \"tool\", \"tool_call_id\": \"c1\", \"content\": \"10:00\"}"
            + "]}"
        );
        then(response.statusCode()).isEqualTo(200);
    }

    @Test
    public void malformed_requests_are_bad_requests() throws Exception {
        for (String body : new String[] {
            "not json", "{}", "{\"messages\": []}", "{\"messages\": [{\"role\": \"robot\", \"content\": \"x\"}]}"
        }) {
            final HttpResponse<String> response = post(body);
            then(response.statusCode()).as(body).isEqualTo(400);
            then(new JSONObject(response.body()).query("/error/type")).isEqualTo("invalid_request_error");
        }
    }

    @Test
    public void only_post_is_allowed() throws Exception {
        final HttpResponse<String> response = HttpClient.newHttpClient().send(
            HttpRequest.newBuilder(URI.create("http://localhost:" + server.port() + "/")).GET().build(),
            HttpResponse.BodyHandlers.ofString()
        );
        then(response.statusCode()).isEqualTo(405);
    }

    @Test
    public void standard_path_answers_like_the_root_path() throws Exception {
        final HttpResponse<String> response = post("/v1/chat/completions", user("use mock hello.txt"));

        then(response.statusCode()).isEqualTo(200);
        then(content(response)).isEqualTo("hello from uzzo-cheater\n");
    }

    @Test
    public void openai_client_with_base_url() {
        final OpenAiChatModel model = OpenAiChatModel.builder()
            .baseUrl("http://localhost:" + server.port() + "/v1")
            .apiKey("none")
            .modelName("test")
            .build();

        then(model.chat("use mock hello.txt")).isEqualTo("hello from uzzo-cheater\n");
    }

    @Test
    public void unsupported_endpoints_are_not_found() throws Exception {
        for (String path : new String[] { "/v1/embeddings", "/v1/models", "/v1/chat/completions/x", "/other" }) {
            final HttpResponse<String> response = post(path, user("use mock hello.txt"));
            then(response.statusCode()).as(path).isEqualTo(404);
            then(new JSONObject(response.body()).query("/error/message").toString()).contains(path);
        }
    }

    // --------------------------------------------------------------------------

    private static String user(final String content) throws Exception {
        return "{\"messages\": [{\"role\": \"user\", \"content\": " + JSONObject.quote(content) + "}]}";
    }

    private HttpResponse<String> post(final String body) throws Exception {
        return post("/", body);
    }

    private HttpResponse<String> post(final String path, final String body) throws Exception {
        return HttpClient.newHttpClient().send(
            HttpRequest.newBuilder(URI.create("http://localhost:" + server.port() + path))
                .header("Content-Type", "application/json")
                .POST(HttpRequest.BodyPublishers.ofString(body))
                .build(),
            HttpResponse.BodyHandlers.ofString()
        );
    }

    private static String content(final HttpResponse<String> response) throws Exception {
        return (String) new JSONObject(response.body()).query("/choices/0/message/content");
    }
}
