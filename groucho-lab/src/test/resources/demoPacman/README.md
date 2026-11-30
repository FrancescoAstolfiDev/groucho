# demoPacman: JPacman under GROUCHO

This directory configures the JPacman demo of `groucho-lab`. There are two Maven profiles, and they
do different things:

| What | Command (from the repository root) | What it does |
|---|---|---|
| **Annotation test** | `mvn -PpacmanProfile verify -pl groucho-lab` | Checks that the methods listed in `model.json` are annotated with `@TestableInVivo`. It does not play a game. |
| **Game with in-vivo sessions** | `mvn -PpacmanGameProfile verify -pl groucho-lab` | Opens the JPacman window; while you play, a move may activate an in-vivo session that runs the **original tests** of jpacman-framework during the live game. |

Both run under the same three agents, in this order:

1. **CROCHET** (`groucho-crochet`): checkpoint and rollback of the session.
2. **groucho-lab**: reads the JSON model and adds `@TestableInVivo` to the listed JPacman methods.
3. **groucho-core**: sees the annotation and injects the call to the in-vivo test.

## Files

| File | Role |
|---|---|
| `demoPacman/model.json` | Model of `pacmanProfile`: methods to annotate (`Game.move`, `Level.move`) and the expected in-vivo test (`PacmanInvivoTestClass.invivoTestMethod`, carving depth 1, other threads not paused). The annotation test only checks these values: the class is not loaded. |
| `demoPacman/testingConfPacman.properties` | Configuration of `pacmanProfile`, passed with `-Dgroucho.config.file.location`: path of `model.json` (read from the classpath), Governance Manager, packages the agents must not transform. |
| `demoPacman/model-original-suite.json` | Model of `pacmanGameProfile`: annotates only `Level.move`, with in-vivo test `PacmanOriginalSuiteInvivoTestClass.invivoTestMethod` (carving depth 1, other threads not paused). |
| `demoPacman/testingConfPacmanOriginalSuite.properties` | Configuration of `pacmanGameProfile`: path of `model-original-suite.json`, Governance Manager, excluded packages (those of `testingConfPacman.properties` plus Mockito/ByteBuddy, Objenesis, AssertJ, JUnit 5, opentest4j, apiguardian). |
| `libs/nl/tudelft/jpacman/...` | JPacman 8.1.1 jar and its `tests` jar (the original tests), in the module-local Maven repository `data-local` (JPacman is not on Maven Central). |
| `groucho-lab/pom.xml`, profile `pacmanProfile` | Runs `PacmanAnnotationTest_IT` with failsafe and the three agents; unit tests (surefire) are skipped. |
| `groucho-lab/pom.xml`, profile `pacmanGameProfile` | Adds the JUnit 5 / AssertJ / `jpacman-framework:tests` dependencies and the source directory `src/pacmanGame/java`, then starts `nl.tudelft.jpacman.Launcher` on the CROCHET JRE with the three agents (exec-maven-plugin, phase `integration-test`). No tests are run by Maven. |

Java classes (package `it.cnr.iasi.saks.groucho.demoPacman`):

| Class | Where | Role |
|---|---|---|
| `PacmanAnnotationTest_IT` | `src/test/java` | Annotation test run by `pacmanProfile`. |
| `PacmanOriginalSuiteInvivoTestClass` | `src/pacmanGame/java` | In-vivo test of `pacmanGameProfile`: runs the original JPacman tests with the JUnit Platform Launcher. |

`src/pacmanGame/java` is compiled only by `pacmanGameProfile` (build-helper-maven-plugin): with
JUnit 5 on the classpath of the default build, surefire would switch to the JUnit Platform provider
and stop running the JUnit 4 tests of groucho-lab. The demoPacman classes are excluded from the
normal build (`mvn install`): they only run through the two profiles.

## Prerequisites

From the repository root, with **JDK 8** (CROCHET does not build with Java 11+):

```bash
export JAVA_HOME=/usr/lib/jvm/java-8-openjdk-amd64
export PATH=$JAVA_HOME/bin:$PATH
mvn clean install
```

The full build is needed once: both profiles use the jars and the CROCHET JRE built in
`groucho-crochet/target` and `groucho-core/target` (the groucho-lab jar is rebuilt by the profile
itself, in the `package` phase).

## 1. Annotation test (`pacmanProfile`)

```bash
mvn -PpacmanProfile verify -pl groucho-lab
```

`pacmanProfile` is off by default and is activated only with `-PpacmanProfile`. It runs
`PacmanAnnotationTest_IT` on the CROCHET JRE with the three agents and with
`-Dgroucho.config.file.location=.../demoPacman/testingConfPacman.properties`. The test checks that:

- `Game.move(Player, Direction)` is annotated;
- `Level.move(Unit, Direction)` is annotated;
- both annotations carry the values of `model.json` (test class, test method, carving depth 1,
  `pauseOtherThreads = false`);
- `Game.start()`, which is not in `model.json`, is **not** annotated.

Expected result: `Tests run: 3, Failures: 0, Errors: 0, Skipped: 0 ... in
it.cnr.iasi.saks.groucho.demoPacman.PacmanAnnotationTest_IT` and `BUILD SUCCESS`. The failsafe
execution already defined in the pom for `SimpleTest_IT` runs too, and prints its own `Tests run: 3`.

On CI it runs only on the `feature/pacman` branch (step "JPacman annotation tests (pacmanProfile)" in
`.github/workflows/ci.yml`).

## 2. Game with in-vivo sessions (`pacmanGameProfile`)

```bash
mvn -PpacmanGameProfile verify -pl groucho-lab
```

It does not need `pacmanProfile` to be run first. Maven compiles the test classes and
`src/pacmanGame/java`, packages groucho-lab, and in the `integration-test` phase starts
`nl.tudelft.jpacman.Launcher` (the main class of jpacman-framework) with the three agents and
`-Dgroucho.config.file.location=.../demoPacman/testingConfPacmanOriginalSuite.properties`.

The JPacman window opens (a graphical display is needed; on WSL use WSLg or an X server). Press
**Start** and play with the arrow keys. Maven waits until the window is closed, then ends with
`BUILD SUCCESS`.

### What happens during the game

1. Every move of Pac-Man or of a ghost goes through the annotated `Level.move`.
2. The Governance Manager (`TestGovernanceManager_ActivationWithProbability`, set in
   `testingConfPacmanOriginalSuite.properties`) activates the in-vivo session with probability `p`.
3. CROCHET takes a checkpoint and GROUCHO calls `PacmanOriginalSuiteInvivoTestClass.invivoTestMethod`,
   which holds the move lock of the level, so the game stays still while it runs, and, if the game is
   still in progress, runs the original tests of jpacman-framework 8.1.1 **as they are**, with the
   JUnit 5 engine. Every test builds its own fixture (`@BeforeEach`, mocks, new maps), as with
   `mvn test` in jpacman-framework: the session is the moment of the game in which they run.
4. At the end of the session CROCHET rolls back: what the tests changed in the heap is undone and the
   game goes on from the state it had before the session.

Tests run in every session: `BoardFactoryTest`, `BoardTest`, `OccupantTest`, `SquareTest`,
`NavigationTest`, `SpriteTest`, and `LevelTest` method by method without `LevelTest.start` (it starts
a ghost that is never stopped, so every session would leave one more thread running until the game
hangs). Not run: `LauncherSmokeTest`, `StartupSystemTest` and the Cucumber `StartupTest`, which open a
second game window. The list is `ORIGINAL_TESTS` in `PacmanOriginalSuiteInvivoTestClass`.

### Output

```
=== game started at 2026-11-29 15:02:11 ===
[demoPacman] 2026-11-29 15:02:11 original tests during the move of Blinky NORTH
[demoPacman] original tests: found=... passed=... failed=0 (so far: passed=... failed=0)
...
=== game ended at 2026-11-29 15:04:37: sessions=12 passed=... failed=0 ===
```

- `game started`: written when the first session of the game starts.
- `original tests during the move of <unit> <direction>`: a session has started on that move.
- `original tests: found / passed / failed`: outcome of this session and the running totals of all
  the sessions of the JVM. If some test fails or is aborted, its stack trace is printed before.
- `game ended`: written when the game window is closed (shutdown hook), with the totals of the game.

### Log of the games

The lines above are printed on the console and also **appended** to
`groucho-lab/target/pacman-game.log`. Every game adds its own block from `game started` to
`game ended`, so the file collects all the games played. The file is written outside the heap, one
line at a time, so the rollback of the sessions does not undo it. Only the lines of the demo are
there: the agents' output stays on the console.

- Another file: `mvn -PpacmanGameProfile verify -pl groucho-lab -Dpacman.game.log=/path/games.log`.
- `mvn clean` deletes `target`, and the log with it: use another path to keep it.
- If no session is activated during a game, that game writes nothing.

### Changing the activation probability

`p` is the static field `probability` of
`TestGovernanceManager_ActivationWithProbability` in groucho-core (`0.5` by default). To change it,
edit that value and reinstall groucho-core:

```bash
mvn -q install -pl groucho-core -DskipTests
```

To use another Governance Manager, change `groucho.governance.manager.class` in
`testingConfPacmanOriginalSuite.properties`.

### Debugging the game

The game JVM is started by exec-maven-plugin, so `mvnDebug` does not help (it debugs Maven). Replace
the property `pacman.game.jvmDebug` (by default a harmless `-Dpacman.game.debug=off`) with the JDWP
agent:

```bash
mvn -PpacmanGameProfile verify -pl groucho-lab \
  -Dpacman.game.jvmDebug=-agentlib:jdwp=transport=dt_socket,server=y,suspend=y,address=5005
```

The JVM prints `Listening for transport dt_socket at address: 5005` and waits. Attach a remote
debugger to `localhost:5005` (IntelliJ: *Run > Edit Configurations > Remote JVM Debug*; VS Code:
`"request": "attach"`). The game window opens only after that. With `suspend=n` the game starts
without waiting.

Where to stop, to see when a move gets a session:

| Breakpoint | What it shows |
|---|---|
| `AbstractGovernanceManager.java:91` (groucho-core), `if (gotLock)`, right after `INVIVO_SESSION_LOCK.tryLock()` | Every annotated `Level.move`. If `gotLock` is `false`, a session is already running and this move is skipped without printing anything. |
| `AbstractGovernanceManager.java:95`, `checkActivation(context)` | The lock was free: here the Governance Manager draws with probability `p`. |
| `AbstractGovernanceManager.java:121`, `... skipped` | The draw failed. |
| `PacmanOriginalSuiteInvivoTestClass.java:131` | The session is active: `c.getOtherReferencesInContext()` holds the unit and the direction of the move. |

- To look only at Pac-Man's moves, add the condition
  `Thread.currentThread().getName().startsWith("AWT-EventQueue")` (Pac-Man moves on the Swing thread,
  the ghosts on their own threads).
- A breakpoint that suspends stops the game too: the ghosts wait on the move lock. To follow the
  sequence of moves without stopping it, use *logpoints* (IntelliJ: breakpoint with *Suspend* off and
  *Evaluate and log*), e.g. at line 91 log `Thread.currentThread().getName() + " lock=" + INVIVO_SESSION_LOCK.isLocked()`.
- Without a debugger, the console already shows `[Thread ID:n] Checking for Activation of Invivo
  Session ...` followed by `... activated` or `... skipped`. The moves skipped by `tryLock` print nothing.

## Troubleshooting

| Symptom | Cause |
|---|---|
| `jre-inst/bin/java` or an agent jar not found | The full build is missing: run `mvn clean install` from the repository root. |
| `has not been tagged` in the annotation test | groucho-lab did not annotate the method: check `groucho.lab.intrument.jsonFile` in the properties and the class/method names in the JSON model. |
| The window does not open | No graphical display available to the JVM. |
| No `[demoPacman] original tests` lines while playing | No session was activated: play longer, or raise `p` in groucho-core. |
| `java.io.IOException: Class not found` in the log | Mock classes generated by Mockito at run time (e.g. `Unit$MockitoMock$...`): groucho-core cannot transform them and goes on. Harmless. |
