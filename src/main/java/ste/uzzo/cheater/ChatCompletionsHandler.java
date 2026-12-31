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

import com.sun.net.httpserver.HttpExchange;
import com.sun.net.httpserver.HttpHandler;
import java.io.IOException;
import java.io.OutputStream;
import java.nio.charset.StandardCharsets;
import dev.langchain4j.model.chat.response.ChatResponse;
import dev.langchain4j.model.chat.response.StreamingChatResponseHandler;
import java.time.Instant;
import java.util.Set;
import java.util.UUID;
import java.util.logging.Logger;
import org.json.JSONArray;
import org.json.JSONObject;
import ste.xtest.llm.DummyChatModel;
import ste.xtest.llm.DummyStreamingChatModel;

/**
 * Serves OpenAI chat completions with a new xtest {@link DummyChatModel} per
 * request: all the simulated behaviour is DummyChatModel's.
 */
public class ChatCompletionsHandler implements HttpHandler {

    /**
     * The OpenAI standard path and the root path (as xtest's AIMockServer).
     */
    public static final Set<String> PATHS = Set.of("/", "/v1/chat/completions");

    private static final Logger LOG = Logger.getLogger(ChatCompletionsHandler.class.getName());

    private final OpenAiMapper mapper = new OpenAiMapper();

    @Override
    public void handle(final HttpExchange exchange) throws IOException {
        try (exchange) {
            final String path = exchange.getRequestURI().getPath();
            if (!PATHS.contains(path)) {
                send(exchange, 404, mapper.toError("unsupported endpoint %s".formatted(path)).toString());
                return;
            }
            if (!"POST".equals(exchange.getRequestMethod())) {
                exchange.getResponseHeaders().add("Allow", "POST");
                send(exchange, 405, mapper.toError("method %s not allowed".formatted(exchange.getRequestMethod())).toString());
                return;
            }
            try {
                final JSONObject request = mapper.parse(
                    new String(exchange.getRequestBody().readAllBytes(), StandardCharsets.UTF_8)
                );
                // messages and tools are logged by DummyChatModel: not repeated here
                LOG.info(() -> "> %s %s model=%s stream=%s tool_choice=%s".formatted(
                    exchange.getRequestMethod(), path, request.optString("model", "-"),
                    mapper.isStream(request), mapper.toolChoice(request).name().toLowerCase()
                ));
                if (mapper.isStream(request)) {
                    stream(exchange, request);
                } else {
                    final DummyChatModel model = new DummyChatModel();
                    model.toolChoice = mapper.toolChoice(request);
                    send(exchange, 200, mapper.toChatCompletion(request, model.chat(mapper.toChatRequest(request))).toString());
                }
            } catch (InvalidRequestException x) {
                send(exchange, 400, mapper.toError(x.getMessage()).toString());
            }
        }
    }

    /**
     * Streams the response of a new {@link DummyStreamingChatModel} as
     * server-sent events: a first chunk with the role, one chunk per partial
     * response, the tool calls if any, a last chunk with the finish reason,
     * and {@code [DONE]}. The request is validated before the stream opens.
     */
    private void stream(final HttpExchange exchange, final JSONObject request) throws IOException {
        final var chatRequest = mapper.toChatRequest(request);
        final DummyStreamingChatModel model = new DummyStreamingChatModel();
        model.toolChoice = mapper.toolChoice(request);

        final String id = "chatcmpl-" + UUID.randomUUID();
        final long created = Instant.now().getEpochSecond();

        exchange.getResponseHeaders().set("Content-Type", "text/event-stream");
        exchange.getResponseHeaders().set("Cache-Control", "no-cache");
        exchange.sendResponseHeaders(200, 0);
        LOG.info("< status=200 (event stream)");

        try (OutputStream out = exchange.getResponseBody()) {
            event(out, mapper.toChunk(request, id, created, new JSONObject().put("role", "assistant").put("content", ""), null).toString());

            final IOException[] error = new IOException[1];
            model.chat(chatRequest, new StreamingChatResponseHandler() {
                @Override
                public void onPartialResponse(final String partial) {
                    write(mapper.toChunk(request, id, created, new JSONObject().put("content", partial), null).toString());
                }

                @Override
                public void onCompleteResponse(final ChatResponse response) {
                    final JSONArray calls = mapper.toToolCallDeltas(response);
                    if (calls != null) {
                        write(mapper.toChunk(request, id, created, new JSONObject().put("tool_calls", calls), null).toString());
                    }
                    write(mapper.toChunk(request, id, created, new JSONObject(), mapper.finishReason(response)).toString());
                }

                @Override
                public void onError(final Throwable x) {
                }

                private void write(final String data) {
                    if (error[0] == null) {
                        try {
                            event(out, data);
                        } catch (IOException x) {
                            error[0] = x;
                        }
                    }
                }
            });
            if (error[0] != null) {
                throw error[0];
            }
            event(out, "[DONE]");
        }
    }

    private static void event(final OutputStream out, final String data) throws IOException {
        out.write(("data: " + data + "\n\n").getBytes(StandardCharsets.UTF_8));
        out.flush();
    }

    private void send(final HttpExchange exchange, final int status, final String body) throws IOException {
        final byte[] bytes = body.getBytes(StandardCharsets.UTF_8);
        exchange.getResponseHeaders().set("Content-Type", "application/json");
        exchange.sendResponseHeaders(status, bytes.length);
        LOG.info(() -> "< status=%d".formatted(status) + ((status == 200) ? "" : " " + body));
        try (OutputStream out = exchange.getResponseBody()) {
            out.write(bytes);
        }
    }
}
