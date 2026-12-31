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

import java.util.logging.Level;
import java.util.logging.Logger;

/**
 * Logging of uzzo-cheater and of xtest's DummyChatModel: INFO with
 * {@code --verbose}, warnings and errors only otherwise.
 */
public final class Logging {

    // strong references: loggers configured here must not be garbage collected
    private static final Logger XTEST = Logger.getLogger("ste.xtest");
    private static final Logger CHEATER = Logger.getLogger("ste.uzzo.cheater");

    private Logging() {
    }

    public static void configure(final boolean verbose) {
        final Level level = verbose ? Level.INFO : Level.WARNING;
        XTEST.setLevel(level);
        CHEATER.setLevel(level);
        if (!verbose) {
            // SLF4J (used by LangChain4j) warns at start-up that it has no provider
            System.setProperty("slf4j.internal.verbosity", "ERROR");
        }
    }
}
