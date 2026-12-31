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

import java.io.File;
import java.net.ServerSocket;
import java.net.URI;
import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.attribute.PosixFilePermissions;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.concurrent.TimeUnit;
import org.json.JSONObject;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;
import static org.assertj.core.api.BDDAssertions.then;

/**
 * Runs the launcher of the distribution built by {@code mvn package}; run with
 * {@code mvn verify}.
 */
public class DistributionIT {

    private static final String NAME = "uzzo-cheater-" + System.getProperty("project.version", "0.0.0");
    private static final Path DIST = Path.of("target", NAME).toAbsolutePath();
    private static final Path LAUNCHER = DIST.resolve("bin/uzzo-cheater");

    @TempDir
    Path cwd;

    private Process process;

    @AfterEach
    public void after() throws Exception {
        if (process != null) {
            process.destroy();
            process.waitFor(10, TimeUnit.SECONDS);
        }
    }

    @Test
    public void distribution_is_a_tar_gz_and_a_directory() {
        then(Path.of("target", NAME + ".tar.gz")).isRegularFile();
        then(LAUNCHER).isExecutable();
        for (String dir : new String[] { "config", "docs", "lib", "mocks" }) {
            then(DIST.resolve(dir)).as(dir).isDirectory();
        }
        // logs go to the user's data directory
        then(DIST.resolve("log")).doesNotExist();
        then(DIST.resolve("lib/" + NAME + ".jar")).isRegularFile();
        then(DIST.resolve("LICENSE")).content().contains("GNU AFFERO GENERAL PUBLIC LICENSE");
    }

    @Test
    public void runs_from_another_directory_on_the_given_port() throws Exception {
        final int port = freePort();

        process = launch(Map.of(), "--port", String.valueOf(port));

        then(waitForPort(port)).isTrue();
    }

    @Test
    public void runs_through_a_symlink() throws Exception {
        final Path link = Files.createSymbolicLink(cwd.resolve("cheater"), LAUNCHER);

        final ProcessBuilder builder = new ProcessBuilder(link.toString(), "--version").directory(cwd.toFile());
        builder.environment().put("XDG_DATA_HOME", cwd.resolve("data").toString());
        final Process p = builder.start();

        then(p.waitFor(30, TimeUnit.SECONDS)).isTrue();
        then(new String(p.getInputStream().readAllBytes(), StandardCharsets.UTF_8).trim())
            .isEqualTo("uzzo-cheater v" + System.getProperty("project.version", "0.0.0"));
    }

    @Test
    public void serves_mocks_from_a_custom_relative_directory() throws Exception {
        // Given
        Files.createDirectories(cwd.resolve("m/llm/mocks"));
        Files.writeString(cwd.resolve("m/llm/mocks/hello.txt"), "hello from m\n");
        final int port = freePort();

        // When
        process = launch(Map.of(), "--port", String.valueOf(port), "--mocks", "m");
        then(waitForPort(port)).isTrue();

        // Then
        final HttpResponse<String> response = HttpClient.newHttpClient().send(
            HttpRequest.newBuilder(URI.create("http://localhost:" + port + "/v1/chat/completions"))
                .POST(HttpRequest.BodyPublishers.ofString(
                    "{\"messages\": [{\"role\": \"user\", \"content\": \"use mock hello.txt\"}]}"
                ))
                .build(),
            HttpResponse.BodyHandlers.ofString()
        );
        then(new JSONObject(response.body()).query("/choices/0/message/content")).isEqualTo("hello from m\n");
    }

    @Test
    public void logs_to_the_console_and_to_rotating_files_in_the_data_directory() throws Exception {
        // Given: the data directory of the user (XDG on Linux) in a temporary folder
        final Path data = cwd.resolve("data");
        final int port = freePort();
        final ProcessBuilder builder = new ProcessBuilder("/bin/bash", LAUNCHER.toString(), "--port", String.valueOf(port))
            .directory(cwd.toFile())
            .redirectOutput(cwd.resolve("out.log").toFile())
            .redirectError(cwd.resolve("console.log").toFile());
        builder.environment().put("XDG_DATA_HOME", data.toString());
        process = builder.start();
        then(waitForPort(port)).isTrue();

        // When
        HttpClient.newHttpClient().send(
            HttpRequest.newBuilder(URI.create("http://localhost:" + port + "/v1/chat/completions"))
                .POST(HttpRequest.BodyPublishers.ofString("{\"messages\": [{\"role\": \"user\", \"content\": \"hi\"}]}"))
                .build(),
            HttpResponse.BodyHandlers.ofString()
        );
        process.destroy();
        process.waitFor(10, TimeUnit.SECONDS);

        // Then: in the console and in the first file of the rotation
        final Path log = data.resolve("uzzo-cheater/logs/uzzo-cheater.0.log");
        then(log).isRegularFile();
        for (Path p : new Path[] { log, cwd.resolve("console.log") }) {
            then(Files.readString(p)).as(p.toString())
                .contains("> POST /v1/chat/completions")
                .contains("> ChatRequest")
                .contains("< status=200");
        }
        then(Files.readString(cwd.resolve("console.log"))).doesNotContain("SLF4J");

        // and the rotation is configured
        then(DIST.resolve("bin/logging.properties")).doesNotExist();
        then(DIST.resolve("config/logging.properties")).content()
            .contains("ste.lazyjava.logging.FileLogHandler.limit")
            .contains("ste.lazyjava.logging.FileLogHandler.count")
            .contains("%g");
    }

    @Test
    public void java_too_old_is_an_error() throws Exception {
        // Given: a JAVA_HOME whose java says it is version 17
        final Path fake = Files.createDirectories(cwd.resolve("jdk17/bin")).resolve("java");
        Files.writeString(fake, "#!/bin/sh\necho 'openjdk version \"17.0.2\" 2022-01-18' >&2\n");
        Files.setPosixFilePermissions(fake, PosixFilePermissions.fromString("rwxr-xr-x"));

        // When
        final Process p = launch(Map.of("JAVA_HOME", cwd.resolve("jdk17").toString()));

        // Then
        then(p.waitFor(30, TimeUnit.SECONDS)).isTrue();
        then(p.exitValue()).isNotZero();
        then(new String(p.getErrorStream().readAllBytes(), StandardCharsets.UTF_8)).contains("Java 21");
    }

    @Test
    public void java_missing_is_an_error() throws Exception {
        // Given: no JAVA_HOME and a PATH with the tools the launcher needs, but no java
        final Path bin = Files.createDirectories(cwd.resolve("bin"));
        for (String tool : new String[] { "readlink", "dirname", "basename" }) {
            Files.createSymbolicLink(bin.resolve(tool), whereIs(tool));
        }
        final Process p = launch(Map.of("JAVA_HOME", "", "PATH", bin.toString()));

        then(p.waitFor(30, TimeUnit.SECONDS)).isTrue();
        then(p.exitValue()).isNotZero();
        then(new String(p.getErrorStream().readAllBytes(), StandardCharsets.UTF_8)).contains("Java 21");
    }

    // --------------------------------------------------------------------------

    private Process launch(final Map<String, String> env, final String... args) throws Exception {
        final List<String> command = new ArrayList<>();
        command.add("/bin/bash");
        command.add(LAUNCHER.toString());
        command.addAll(List.of(args));
        final ProcessBuilder builder = new ProcessBuilder(command).directory(cwd.toFile());
        // logs in a temporary data directory, not in the one of the user
        builder.environment().put("XDG_DATA_HOME", cwd.resolve("data").toString());
        builder.environment().putAll(env);
        builder.redirectOutput(cwd.resolve("out.log").toFile());
        if (env.isEmpty()) {
            builder.redirectError(cwd.resolve("err.log").toFile());
        }
        return builder.start();
    }

    private static Path whereIs(final String tool) {
        for (String dir : System.getenv("PATH").split(File.pathSeparator)) {
            final Path candidate = Path.of(dir, tool);
            if (Files.isExecutable(candidate)) {
                return candidate;
            }
        }
        throw new IllegalStateException(tool + " not found");
    }

    private static int freePort() throws Exception {
        try (ServerSocket s = new ServerSocket(0)) {
            return s.getLocalPort();
        }
    }

    private static boolean waitForPort(final int port) throws Exception {
        for (int i = 0; i < 100; ++i) {
            try (java.net.Socket s = new java.net.Socket("localhost", port)) {
                return true;
            } catch (Exception x) {
                Thread.sleep(100);
            }
        }
        return false;
    }
}
