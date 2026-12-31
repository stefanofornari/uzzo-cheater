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
        then(out.toString()).contains("--port", "--mocks", "--help", "--version").doesNotContain("--verbose");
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
