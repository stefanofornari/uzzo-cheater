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

import java.io.ByteArrayOutputStream;
import java.net.URI;
import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;
import java.util.ArrayList;
import java.util.List;
import java.util.logging.Handler;
import java.util.logging.Level;
import java.util.logging.LogRecord;
import java.util.logging.Logger;
import java.io.PrintWriter;
import java.net.ServerSocket;
import java.net.Socket;
import java.nio.file.Files;
import java.nio.file.Path;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;
import picocli.CommandLine;
import static org.assertj.core.api.BDDAssertions.then;

public class CheaterCommandTest {

    @TempDir
    Path home;

    private CheaterCommand command;
    private final ByteArrayOutputStream out = new ByteArrayOutputStream();
    private final ByteArrayOutputStream err = new ByteArrayOutputStream();

    @AfterEach
    public void after() {
        if (command != null) {
            command.stop();
        }
    }

    @Test
    public void default_port_is_8080() {
        command = new CheaterCommand();
        new CommandLine(command).parseArgs();

        then(command.port).isEqualTo(8080);
    }

    @Test
    public void starts_on_the_given_port_and_prints_port_and_mocks() throws Exception {
        // Given
        final Path mocks = Files.createDirectory(home.resolve("m"));
        final int port = freePort();

        // When
        then(start("--port", String.valueOf(port), "--mocks", mocks.toString())).isZero();

        // Then
        then(listening(port)).isTrue();
        then(out.toString())
            .contains("port " + port)
            .contains("mocks " + mocks)
            .contains("base URL: http://localhost:" + port + "/v1")
            .contains("chat URL: http://localhost:" + port + "/v1/chat/completions");
    }

    @Test
    public void version_prints_the_project_version() {
        then(start("--version")).isZero();
        then(out.toString().trim()).isEqualTo("uzzo-cheater v0.0.0");
    }

    @Test
    public void help_prints_the_usage_of_all_options() {
        then(start("--help")).isZero();
        then(out.toString()).contains("--port", "--mocks", "--help", "--version");
    }

    @Test
    public void quiet_by_default() throws Exception {
        final List<String> logs = captureLogs();

        then(start("--port", String.valueOf(freePort()), "--mocks", home.toString())).isZero();
        chat();

        then(logs).isEmpty();
    }

    @Test
    public void verbose_logs_the_request_and_the_model_activity() throws Exception {
        final List<String> logs = captureLogs();

        then(start("--verbose", "--port", String.valueOf(freePort()), "--mocks", home.toString())).isZero();
        chat();

        then(logs).anySatisfy(l -> then(l).contains("POST /v1/chat/completions", "model=test", "stream=false", "tool_choice=auto"));
        then(logs).anySatisfy(l -> then(l).contains("> ChatRequest", "toolSpecifications=[ToolSpecification { name = \"get_time\""));
        then(logs).anySatisfy(l -> then(l).contains("status=200"));
        // no duplicates: messages and tools are logged once, by the model
        then(logs).filteredOn(l -> l.contains("get_time") && !l.contains("Requesting")).hasSize(2);
    }

    @Test
    public void help_lists_verbose() {
        then(start("--help")).isZero();
        then(out.toString()).contains("--verbose");
    }

    @Test
    public void invalid_port_is_a_usage_error() {
        then(start("--port", "abc")).isNotZero();
        then(err.toString()).contains("--port");
    }

    @Test
    public void missing_mocks_directory_is_an_error() {
        final Path missing = home.resolve("does-not-exist");

        then(start("--mocks", missing.toString())).isNotZero();
        then(err.toString()).contains(missing.toString());
    }

    // --------------------------------------------------------------------------

    private int start(final String... args) {
        command = new CheaterCommand();
        command.waitForShutdown = false;
        return new CommandLine(command)
            .setOut(new PrintWriter(out, true))
            .setErr(new PrintWriter(err, true))
            .execute(args);
    }

    private final List<Handler> handlers = new ArrayList<>();

    @AfterEach
    public void removeHandlers() {
        handlers.forEach(h -> Logger.getLogger("").removeHandler(h));
    }

    private List<String> captureLogs() {
        final List<String> logs = new ArrayList<>();
        final Handler handler = new Handler() {
            @Override
            public void publish(final LogRecord r) {
                if (r.getLevel().intValue() >= Level.INFO.intValue()
                    && Logger.getLogger(r.getLoggerName()).isLoggable(r.getLevel())) {
                    logs.add(r.getLoggerName() + " " + r.getMessage());
                }
            }

            @Override
            public void flush() {
            }

            @Override
            public void close() {
            }
        };
        handler.setLevel(Level.ALL);
        Logger.getLogger("").addHandler(handler);
        handlers.add(handler);
        return logs;
    }

    private void chat() throws Exception {
        final int port = command.port();
        HttpClient.newHttpClient().send(
            HttpRequest.newBuilder(URI.create("http://localhost:" + port + "/v1/chat/completions"))
                .POST(HttpRequest.BodyPublishers.ofString(
                    "{\"model\": \"test\", \"messages\": [{\"role\": \"user\", \"content\": \"execute tool get_time\"}],"
                    + " \"tools\": [{\"type\": \"function\", \"function\": {\"name\": \"get_time\"}}]}"
                ))
                .build(),
            HttpResponse.BodyHandlers.ofString()
        );
    }

    private static int freePort() throws Exception {
        try (ServerSocket s = new ServerSocket(0)) {
            return s.getLocalPort();
        }
    }

    private static boolean listening(final int port) {
        try (Socket s = new Socket("localhost", port)) {
            return true;
        } catch (Exception x) {
            return false;
        }
    }
}
