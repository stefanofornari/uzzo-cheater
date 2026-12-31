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

import dev.langchain4j.agent.tool.ToolExecutionRequest;
import dev.langchain4j.agent.tool.ToolSpecification;
import dev.langchain4j.data.message.AiMessage;
import dev.langchain4j.data.message.ChatMessage;
import dev.langchain4j.data.message.SystemMessage;
import dev.langchain4j.data.message.ToolExecutionResultMessage;
import dev.langchain4j.data.message.UserMessage;
import dev.langchain4j.model.chat.request.ChatRequest;
import dev.langchain4j.model.chat.request.ToolChoice;
import dev.langchain4j.model.chat.response.ChatResponse;
import java.time.Instant;
import java.util.ArrayList;
import java.util.List;
import java.util.UUID;
import org.json.JSONArray;
import org.json.JSONException;
import org.json.JSONObject;

/**
 * Translates between the OpenAI chat completions JSON and LangChain4j.
 */
public class OpenAiMapper {

    public static final String DEFAULT_MODEL = "uzzo-cheater";

    public JSONObject parse(final String body) {
        final JSONObject request;
        try {
            request = new JSONObject(body);
        } catch (JSONException x) {
            throw new InvalidRequestException("the request body is not a valid JSON object");
        }
        final JSONArray messages = request.optJSONArray("messages");
        if (messages == null || messages.isEmpty()) {
            throw new InvalidRequestException("'messages' must be a non-empty array");
        }
        return request;
    }

    public ChatRequest toChatRequest(final JSONObject request) {
        final List<ChatMessage> messages = new ArrayList<>();
        for (Object message : request.getJSONArray("messages")) {
            if (!(message instanceof JSONObject m)) {
                throw new InvalidRequestException("each message must be an object");
            }
            messages.add(toChatMessage(m));
        }
        return ChatRequest.builder().messages(messages).toolSpecifications(toolSpecifications(request)).build();
    }

    /**
     * {@code tool_choice}: "none", "required" (or a specific function), else "auto".
     */
    public ToolChoice toolChoice(final JSONObject request) {
        final Object choice = request.opt("tool_choice");
        if ("none".equals(choice)) {
            return ToolChoice.NONE;
        }
        if ("required".equals(choice) || (choice instanceof JSONObject)) {
            return ToolChoice.REQUIRED;
        }
        return ToolChoice.AUTO;
    }

    public JSONObject toChatCompletion(final JSONObject request, final ChatResponse response) {
        final AiMessage ai = response.aiMessage();
        final String text = ai.text();
        final JSONObject message = new JSONObject()
            .put("role", "assistant")
            .put("content", (text == null) ? JSONObject.NULL : text);
        if (ai.hasToolExecutionRequests()) {
            final JSONArray calls = new JSONArray();
            for (ToolExecutionRequest call : ai.toolExecutionRequests()) {
                calls.put(new JSONObject()
                    .put("id", call.id())
                    .put("type", "function")
                    .put("function", new JSONObject()
                        .put("name", call.name())
                        .put("arguments", call.arguments())));
            }
            message.put("tool_calls", calls);
        }
        return new JSONObject()
            .put("id", "chatcmpl-" + UUID.randomUUID())
            .put("object", "chat.completion")
            .put("created", Instant.now().getEpochSecond())
            .put("model", request.optString("model", DEFAULT_MODEL))
            .put("choices", new JSONArray().put(new JSONObject()
                .put("index", 0)
                .put("message", message)
                .put("finish_reason", finishReason(response))))
            .put("usage", new JSONObject()
                .put("prompt_tokens", 0)
                .put("completion_tokens", 0)
                .put("total_tokens", 0));
    }

    /**
     * A {@code chat.completion.chunk}; {@code finishReason} is null for chunks
     * that are not the last one.
     */
    public JSONObject toChunk(
        final JSONObject request, final String id, final long created,
        final JSONObject delta, final String finishReason
    ) {
        return new JSONObject()
            .put("id", id)
            .put("object", "chat.completion.chunk")
            .put("created", created)
            .put("model", request.optString("model", DEFAULT_MODEL))
            .put("choices", new JSONArray().put(new JSONObject()
                .put("index", 0)
                .put("delta", delta)
                .put("finish_reason", (finishReason == null) ? JSONObject.NULL : finishReason)));
    }

    /**
     * The tool calls of a complete response as a {@code delta.tool_calls}
     * array, or null if there are none.
     */
    public JSONArray toToolCallDeltas(final ChatResponse response) {
        final AiMessage ai = response.aiMessage();
        if (!ai.hasToolExecutionRequests()) {
            return null;
        }
        final JSONArray calls = new JSONArray();
        for (ToolExecutionRequest call : ai.toolExecutionRequests()) {
            calls.put(new JSONObject()
                .put("index", calls.length())
                .put("id", call.id())
                .put("type", "function")
                .put("function", new JSONObject()
                    .put("name", call.name())
                    .put("arguments", call.arguments())));
        }
        return calls;
    }

    public String finishReason(final ChatResponse response) {
        return response.aiMessage().hasToolExecutionRequests() ? "tool_calls" : "stop";
    }

    public boolean isStream(final JSONObject request) {
        return request.optBoolean("stream", false);
    }

    public JSONObject toError(final String message) {
        return new JSONObject().put("error", new JSONObject()
            .put("message", message)
            .put("type", "invalid_request_error"));
    }

    // --------------------------------------------------------------------------

    /**
     * The {@code tools} of type function; only name and description are kept,
     * that is what DummyChatModel matches on.
     */
    private List<ToolSpecification> toolSpecifications(final JSONObject request) {
        final List<ToolSpecification> specifications = new ArrayList<>();
        final JSONArray tools = request.optJSONArray("tools");
        if (tools != null) {
            for (int i = 0; i < tools.length(); ++i) {
                final JSONObject function = tools.optJSONObject(i, new JSONObject()).optJSONObject("function");
                if (function == null || function.optString("name").isEmpty()) {
                    throw new InvalidRequestException("each tool must be a function with a name");
                }
                specifications.add(ToolSpecification.builder()
                    .name(function.getString("name"))
                    .description(function.optString("description", null))
                    .build());
            }
        }
        return specifications;
    }

    private ChatMessage toChatMessage(final JSONObject message) {
        final String role = message.optString("role");
        return switch (role) {
            case "system", "developer" -> SystemMessage.from(text(message));
            case "user" -> UserMessage.from(text(message));
            case "assistant" -> toAiMessage(message);
            case "tool" -> ToolExecutionResultMessage.from(
                message.optString("tool_call_id"), message.optString("name", null), text(message)
            );
            default -> throw new InvalidRequestException("unsupported message role '%s'".formatted(role));
        };
    }

    private AiMessage toAiMessage(final JSONObject message) {
        final List<ToolExecutionRequest> requests = new ArrayList<>();
        final JSONArray calls = message.optJSONArray("tool_calls");
        if (calls != null) {
            for (int i = 0; i < calls.length(); ++i) {
                final JSONObject call = calls.getJSONObject(i);
                final JSONObject function = call.optJSONObject("function", new JSONObject());
                requests.add(ToolExecutionRequest.builder()
                    .id(call.optString("id"))
                    .name(function.optString("name"))
                    .arguments(function.optString("arguments", "{}"))
                    .build());
            }
        }
        final String text = text(message);
        if (requests.isEmpty()) {
            return AiMessage.from(text);
        }
        return (text.isEmpty()) ? AiMessage.from(requests) : AiMessage.from(text, requests);
    }

    /**
     * The text of a message content given as a string or as an array of parts.
     */
    private String text(final JSONObject message) {
        final Object content = message.opt("content");
        if (content instanceof String s) {
            return s;
        }
        final StringBuilder text = new StringBuilder();
        if (content instanceof JSONArray parts) {
            for (int i = 0; i < parts.length(); ++i) {
                final JSONObject part = parts.optJSONObject(i);
                if (part != null && "text".equals(part.optString("type"))) {
                    if (!text.isEmpty()) {
                        text.append('\n');
                    }
                    text.append(part.optString("text"));
                }
            }
        }
        return text.toString();
    }
}
