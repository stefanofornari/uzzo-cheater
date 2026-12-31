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

import java.nio.file.Files;
import java.nio.file.Path;
import java.util.concurrent.Callable;
import java.util.concurrent.CountDownLatch;
import picocli.CommandLine.Command;
import picocli.CommandLine.Model.CommandSpec;
import picocli.CommandLine.Option;
import picocli.CommandLine.ParameterException;
import picocli.CommandLine.Spec;

/**
 * Command line of uzzo-cheater: starts the server and waits until the process
 * is stopped.
 */
@Command(
    name = "uzzo-cheater",
    mixinStandardHelpOptions = true,
    versionProvider = VersionProvider.class,
    description = "An LLM simulator that can interact with an agent via the OpenAI chat API"
)
public class CheaterCommand implements Callable<Integer> {

    @Option(names = "--port", description = "The TCP port to listen to (default: ${DEFAULT-VALUE})", defaultValue = "8080")
    int port;

    @Option(names = "--mocks", description = "The directory of the mocks (default: ${DEFAULT-VALUE})", defaultValue = "${sys:uzzo.cheater.mocks:-mocks}")
    Path mocks;

    @Option(names = "--verbose", description = "Log each request and the activity of the simulated model")
    boolean verbose;

    @Spec
    CommandSpec spec;

    boolean waitForShutdown = true;

    private CheaterServer server;
    private final CountDownLatch stopped = new CountDownLatch(1);

    @Override
    public Integer call() throws Exception {
        if (!Files.isDirectory(mocks)) {
            throw new ParameterException(spec.commandLine(), "mocks directory '%s' not found".formatted(mocks));
        }

        Logging.configure(verbose);

        server = new CheaterServer(port);
        server.start();

        final String baseUrl = "http://localhost:%d/v1".formatted(server.port());
        spec.commandLine().getOut().println("""
            uzzo-cheater listening on port %d, mocks %s
              base URL: %s
              chat URL: %s/chat/completions""".formatted(server.port(), mocks, baseUrl, baseUrl));

        if (waitForShutdown) {
            Runtime.getRuntime().addShutdownHook(new Thread(this::stop));
            stopped.await();
        }

        return 0;
    }

    /**
     * The port the server listens to, once started.
     */
    public int port() {
        return server.port();
    }

    public void stop() {
        if (server != null) {
            server.stop();
            server = null;
        }
        stopped.countDown();
    }
}
