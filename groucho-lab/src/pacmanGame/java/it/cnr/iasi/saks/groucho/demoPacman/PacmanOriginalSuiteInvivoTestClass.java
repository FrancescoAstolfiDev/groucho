/*
 * This file is part of the GROUCHO project.
 *
 * GROUCHO is free software: you can redistribute it and/or modify
 * it under the terms of the GNU General Public License as published by
 * the Free Software Foundation, either version 3 of the License, or
 * (at your option) any later version.
 *
 * GROUCHO is distributed in the hope that it will be useful,
 * but WITHOUT ANY WARRANTY; without even the implied warranty of
 * MERCHANTABILITY or FITNESS FOR A PARTICULAR PURPOSE.  See the
 * GNU General Public License for more details.
 *
 * You should have received a copy of the GNU General Public License
 * along with GROUCHO.  If not, see <https://www.gnu.org/licenses/>
 *
 */
package it.cnr.iasi.saks.groucho.demoPacman;

import static org.junit.platform.engine.discovery.DiscoverySelectors.selectClass;
import static org.junit.platform.engine.discovery.DiscoverySelectors.selectMethod;

import java.io.IOException;
import java.io.PrintWriter;
import java.io.StringWriter;
import java.lang.reflect.Field;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.Paths;
import java.nio.file.StandardOpenOption;
import java.text.SimpleDateFormat;
import java.util.Date;

import org.junit.platform.engine.DiscoverySelector;
import org.junit.platform.launcher.Launcher;
import org.junit.platform.launcher.LauncherDiscoveryRequest;
import org.junit.platform.launcher.core.LauncherDiscoveryRequestBuilder;
import org.junit.platform.launcher.core.LauncherFactory;
import org.junit.platform.launcher.listeners.SummaryGeneratingListener;
import org.junit.platform.launcher.listeners.TestExecutionSummary;

import it.cnr.iasi.saks.groucho.common.Context;
import nl.tudelft.jpacman.level.Level;

/**
 * In-vivo test class of demoPacman/model-original-suite.json: when the session is activated on
 * Level.move(Unit, Direction), it runs the original tests of jpacman-framework (jar with classifier
 * "tests") AS THEY ARE, with the JUnit 5 engine: every test builds its own fixture (@BeforeEach,
 * mocks, new maps), exactly as with "mvn test" in jpacman-framework. No live object is given to the
 * tests: the session is only the moment of the game in which they run.
 *
 * Not run: LauncherSmokeTest, StartupSystemTest and the Cucumber StartupTest, which open a second
 * game window (a new Launcher) while the live game is paused, and the classes in the package
 * nl.tudelft.jpacman.invivo, which are not original tests.
 *
 * This class is in src/pacmanGame/java, a test source directory added only by the pacmanGameProfile
 * (build-helper-maven-plugin), together with the JUnit 5 dependencies it imports. With JUnit 5 on
 * the classpath of the default build, surefire would switch to the JUnit Platform provider and stop
 * running the JUnit 4 tests of groucho-lab: the default build neither sees these dependencies nor
 * compiles this class.
 *
 * The tests run on the thread of the intercepted move, holding the move lock of the level, and are
 * skipped if the game is no longer in progress: the rollback of the session (on the Level and
 * everything reachable from it, the executors and the threads of the ghosts included) must not undo
 * a game that ended during the session, otherwise the next Game.stop() crashes the JVM (SIGSEGV in
 * Thread.isInterrupted).
 *
 * Every line printed by the sessions is also appended to the log file of the game (system property
 * "pacman.game.log", set by the pacmanGameProfile; default pacman-game.log in the working directory):
 * a header when the first session of the game starts, the outcome of every session and, when the
 * game window is closed, a summary of the whole game. The file is opened, written and closed at every
 * line: it is outside the heap, so the rollback of the session does not undo it, and no buffer of a
 * writer can be lost with the rollback. The games played one after the other are appended to the same
 * file.
 */
public class PacmanOriginalSuiteInvivoTestClass {

    /**
     * The original tests of jpacman-framework 8.1.1 that are run in every session: a whole test class,
     * or "class#method" for a single test method.
     *
     * LevelTest is listed method by method to leave out LevelTest.start: it starts a level with a mock
     * ghost and never stops it, so the executor of that ghost keeps running after the test. With
     * "mvn test" the JVM ends right after, here it is one more thread in every session, until GROUCHO
     * can no longer pause all the threads at the start of a session and the game hangs.
     */
    private static final String[] ORIGINAL_TESTS = {
        "nl.tudelft.jpacman.board.BoardFactoryTest",
        "nl.tudelft.jpacman.board.BoardTest",
        "nl.tudelft.jpacman.board.OccupantTest",
        "nl.tudelft.jpacman.board.SquareTest",
        "nl.tudelft.jpacman.level.LevelTest#noStart",
        "nl.tudelft.jpacman.level.LevelTest#stop",
        "nl.tudelft.jpacman.level.LevelTest#startStop",
        "nl.tudelft.jpacman.level.LevelTest#registerPlayer",
        "nl.tudelft.jpacman.level.LevelTest#registerPlayerTwice",
        "nl.tudelft.jpacman.level.LevelTest#registerSecondPlayer",
        "nl.tudelft.jpacman.level.LevelTest#registerThirdPlayer",
        "nl.tudelft.jpacman.npc.ghost.NavigationTest",
        "nl.tudelft.jpacman.sprite.SpriteTest"
    };

    /** Outcomes of all the sessions run so far in this JVM. */
    private static long passed;
    private static long failed;
    private static long sessions;

    /** Log file of the game: lines are appended, the file is never truncated. */
    private static final Path LOG_FILE = Paths.get(System.getProperty("pacman.game.log", "pacman-game.log"));

    static {
        log("=== game started at " + now() + " ===");
        // the window of JPacman closes with EXIT_ON_CLOSE (System.exit): the hook writes the summary
        Runtime.getRuntime().addShutdownHook(new Thread(new Runnable() {
            @Override
            public void run() {
                synchronized (PacmanOriginalSuiteInvivoTestClass.class) {
                    log("=== game ended at " + now() + ": sessions=" + sessions
                            + " passed=" + passed + " failed=" + failed + " ===");
                }
            }
        }, "pacman-game-log"));
    }

    public boolean invivoTestMethod(final Context c) throws Exception {
        final Level level = (Level) c.getInstrumentedObject();

        // the ghosts move on their own threads and Pac-Man on the Swing thread: holding the lock of
        // Level.move keeps the level still (and the game cannot end) until the tests are over
        synchronized (moveLock(level)) {
            if (!level.isInProgress()) {
                return true;
            }
            log("[demoPacman] " + now() + " original tests during the move of "
                    + c.getOtherReferencesInContext().get(0).getClass().getSimpleName()
                    + " " + c.getOtherReferencesInContext().get(1));
            runOriginalTests();
        }
        return true;
    }

    /** Runs ORIGINAL_TESTS with the JUnit Platform Launcher, the API that surefire uses. */
    private static void runOriginalTests() {
        // 1. where the tests are: selectClass("class") or selectMethod("class#method")
        DiscoverySelector[] selected = new DiscoverySelector[ORIGINAL_TESTS.length];
        for (int i = 0; i < ORIGINAL_TESTS.length; i++) {
            selected[i] = ORIGINAL_TESTS[i].contains("#") ? selectMethod(ORIGINAL_TESTS[i]) : selectClass(ORIGINAL_TESTS[i]);
        }

        // 2. what to run, in an immutable request
        LauncherDiscoveryRequest request = LauncherDiscoveryRequestBuilder.request()
                .selectors(selected)
                .build();

        // 3. who records the outcomes, 4. who runs the tests (the engines found on the classpath),
        // 5. discovery and execution, on this thread
        SummaryGeneratingListener listener = new SummaryGeneratingListener();
        Launcher launcher = LauncherFactory.create();
        launcher.execute(request, listener);

        // 6. the summary, as surefire prints it
        TestExecutionSummary summary = listener.getSummary();
        long succeeded = summary.getTestsSucceededCount();
        long notPassed = summary.getTestsFailedCount() + summary.getTestsAbortedCount();
        if (notPassed > 0) {
            StringWriter failures = new StringWriter();
            summary.printFailuresTo(new PrintWriter(failures, true));
            log(failures.toString());
        }
        synchronized (PacmanOriginalSuiteInvivoTestClass.class) {
            sessions++;
            passed += succeeded;
            failed += notPassed;
            log("[demoPacman] original tests: found=" + summary.getTestsFoundCount()
                    + " passed=" + succeeded + " failed=" + notPassed
                    + " (so far: passed=" + passed + " failed=" + failed + ")");
        }
    }

    /** Prints the line on the console and appends it to the log file of the game. */
    private static synchronized void log(String line) {
        System.out.println(line);
        try {
            Files.write(LOG_FILE, (line + System.lineSeparator()).getBytes(StandardCharsets.UTF_8),
                    StandardOpenOption.CREATE, StandardOpenOption.APPEND);
        } catch (IOException e) {
            System.out.println("[demoPacman] cannot write the log file " + LOG_FILE.toAbsolutePath() + ": " + e);
        }
    }

    private static String now() {
        return new SimpleDateFormat("yyyy-MM-dd HH:mm:ss").format(new Date());
    }

    /** @return the private lock that Level.move holds while it moves a unit */
    private static Object moveLock(Level level) {
        try {
            Field field = Level.class.getDeclaredField("moveLock");
            field.setAccessible(true);
            return field.get(level);
        } catch (ReflectiveOperationException e) {
            throw new IllegalStateException(e);
        }
    }
}
