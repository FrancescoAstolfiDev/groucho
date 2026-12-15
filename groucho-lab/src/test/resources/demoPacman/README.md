# demoPacman: JPacman under GROUCHO

This directory configures the JPacman demo of `groucho-lab`. There are two Maven profiles, and they
do different things:

| What | Command (from the repository root) | What it does |
|---|---|---|
| **Annotation test** | `mvn -PpacmanProfile verify -pl groucho-lab` | Checks that the methods listed in `model.json` are annotated with `@TestableInVivo`. It does not play a game. |
| **Game with in-vivo sessions** | `mvn -PpacmanGameProfile verify -pl groucho-lab` | Opens the JPacman window; while you play, a move whose state the LSH server has not seen yet activates an in-vivo session that runs the **original tests** of jpacman-framework during the live game. The LSH server must be running. |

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
| `demoPacman/testingConfPacmanGame.properties` | Configuration of `pacmanGameProfile`, the only one: path of `model-original-suite.json`, the Governance Manager (all the available ones are listed, only one line `groucho.governance.manager.class` is left uncommented; the keys of `GovernanceManagerQueuedByHistory`), the `ConfigurableStateCarver` and its options, excluded packages (those of `testingConfPacman.properties`, plus the libraries of the original JPacman tests and the LSH client). |
| `libs/nl/tudelft/jpacman/...` | JPacman 8.1.1 jar and its `tests` jar (the original tests), in the module-local Maven repository `data-local` (JPacman is not on Maven Central). |
| `groucho-lab/pom.xml`, profile `pacmanProfile` | Runs `PacmanAnnotationTest_IT` with failsafe and the three agents; unit tests (surefire) are skipped. |
| `groucho-lab/pom.xml`, profile `pacmanGameProfile` | Adds the JUnit 5 / AssertJ / `jpacman-framework:tests` dependencies and the source directory `src/pacmanGame/java`, then starts `nl.tudelft.jpacman.Launcher` on the CROCHET JRE with the three agents (exec-maven-plugin, phase `integration-test`). No tests are run by Maven. |

Java classes (package `it.cnr.iasi.saks.groucho.demoPacman`):

| Class | Where | Role |
|---|---|---|
| `PacmanAnnotationTest_IT` | `src/test/java` | Annotation test run by `pacmanProfile`. |
| `PacmanOriginalSuiteInvivoTestClass` | `src/pacmanGame/java` | In-vivo test of `pacmanGameProfile`: runs the original JPacman tests with the JUnit Platform Launcher. |
| `StateCarverComparisonTest` | `src/test/java` (package `...groucho.lab.statecarver`) | Unit test of the normal build: for small dummy objects (a `DummyClass`, grids of cells) the state expected from the `ParametricStateCarver` (the original `StateCarver` with the same depth and the final fields) and from the `ConfigurableStateCarver` with every option. |

There are no Governance Managers or state carvers specific to JPacman: the Governance Managers are those of
`gm_history`, the state carver is the `ConfigurableStateCarver` of groucho-lab (package `it.cnr.iasi.saks.groucho.lab.statecarver`), configured in the
`.properties` file.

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

### The jpacman-framework jars

The two jars are already in `groucho-lab/src/test/resources/libs`: repeat these steps only after a
change to jpacman-framework. All the commands are run **from the root of the groucho repository**, with
JDK 8 (`localRepositoryPath` is relative: from another directory the jars end up in the wrong place).

1. Build the jars (here jpacman-framework is next to groucho: adapt the path). Use `package` and not
   `install`, which would put the fat jar in `~/.m2`:

   ```bash
   JPACMAN=../jpacman-framework
   (cd $JPACMAN && mvn clean package -DskipTests)
   ```

2. Install the main jar. Take `original-jpacman-framework-8.1.1.jar`: the one without `original-` is a
   fat jar, with a Guava that conflicts with the one of groucho-lab:

   ```bash
   mvn org.apache.maven.plugins:maven-install-plugin:2.5.2:install-file \
     -Dfile=$HOME/tesi/jpacman-framework/target/original-jpacman-framework-8.1.1.jar \
     -DgroupId=nl.tudelft.jpacman -DartifactId=jpacman-framework -Dversion=8.1.1 \
     -Dpackaging=jar -DgeneratePom=true \
     -DlocalRepositoryPath=groucho-lab/src/test/resources/libs -DcreateChecksum=true
   ```

3. Install the jar of the tests (classifier `tests`):

   ```bash
   mvn org.apache.maven.plugins:maven-install-plugin:2.5.2:install-file \
     -Dfile=$HOME/tesi/jpacman-framework/target/jpacman-framework-8.1.1-tests.jar \
     -DgroupId=nl.tudelft.jpacman -DartifactId=jpacman-framework -Dversion=8.1.1 \
     -Dclassifier=tests -Dpackaging=jar -DgeneratePom=false \
     -DlocalRepositoryPath=groucho-lab/src/test/resources/libs -DcreateChecksum=true
   ```

4. Delete the copy in the Maven cache. The version does not change, so Maven would keep using the old jars:

   ```bash
   rm -rf ~/.m2/repository/nl/tudelft/jpacman/jpacman-framework/8.1.1
   ```

The plugin version is fixed because `createChecksum` updates the `.md5` and `.sha1` files only in 2.x.

The dependencies are already in `groucho-lab/pom.xml`:

```xml
<!-- the module-local repository -->
<repository>
	<id>data-local</id>
	<name>data</name>
	<url>file://${project.basedir}/src/test/resources/libs</url>
</repository>

<!-- main jar: dependencies of the module -->
<dependency>
	<groupId>nl.tudelft.jpacman</groupId>
	<artifactId>jpacman-framework</artifactId>
	<version>8.1.1</version>
	<scope>test</scope>
</dependency>

<!-- jar of the tests: dependencies of pacmanGameProfile -->
<dependency>
	<groupId>nl.tudelft.jpacman</groupId>
	<artifactId>jpacman-framework</artifactId>
	<version>8.1.1</version>
	<classifier>tests</classifier>
	<scope>test</scope>
</dependency>
```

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
`-Dgroucho.config.file.location=.../demoPacman/testingConfPacmanGame.properties`.

**Start the LSH server first** (see "The LSH server" below) when the Governance Manager is one of
`gm_history`: without it the manager prints `server error` at every move and activates no session.

The JPacman window opens (a graphical display is needed; on WSL use WSLg or an X server). Press
**Start** and play with the arrow keys. Maven waits until the window is closed, then ends with
`BUILD SUCCESS`.

### What happens during the game

1. Every move of Pac-Man or of a ghost goes through the annotated `Level.move`.
2. The Governance Manager (the `groucho.governance.manager.class` line left uncommented in
   `testingConfPacmanGame.properties`; for a manager of `gm_history`, such as `GovernanceManagerBasic`)
   carves the state of the `Level` (the in-vivo object) with the `ConfigurableStateCarver` and asks the
   LSH server whether it is new: only a new state activates the in-vivo session, and is then marked as
   known. `SimpleGovernanceManager` always activates it, `TestGovernanceManager_ActivationWithProbability`
   with probability `p`, without the server.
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
`groucho-lab/target/pacman-game.log` (path set by `pacman.game.log` in `pacmanGameProfile`). Every game adds its own block from `game started` to
`game ended`, so the file collects all the games played. The file is written outside the heap, one
line at a time, so the rollback of the sessions does not undo it. Only the lines of the demo are
there: the agents' output stays on the console.

- Another file: `mvn -PpacmanGameProfile verify -pl groucho-lab -Dpacman.game.log=/path/games.log`.
- `mvn clean` deletes `target`, and the log with it: use another path to keep it.
- If no session is activated during a game, that game writes nothing.

### The state of the Level

The state sent to the LSH server is the `Level` carved by the `ConfigurableStateCarver` of groucho-lab
(`groucho.lab.governance.stateCarver=configurable`). The original `StateCarver` skips the final fields,
and in JPacman everything that describes a level is final (`board`, `npcs`, `players`, the squares and
their occupants): with it every `Level` gives `{inProgress-->true%startSquareIndex-->0}`, and the LSH server
would see a single state for the whole game.

The options are the `groucho.statecarver.*` lines of the `.properties` file:

| Option | Why for JPacman |
|---|---|
| `depth=4` | Level, Board, the inner array of the `Square[][]`, squares, what is on each square: an inner array uses one level, as an object. It replaces the depth of the Context: the callback of groucho-core always uses 1, whatever the `carvingDepth` of the JSON. |
| `processFinalFields`, `processSuperclassFields` | `board`, `npcs`, `players` are final; the square of a unit is in its superclass `Unit`. |
| `writeClassNames`, `expandNestedArrays` | The board is a `Square[][]` of `Wall` and `Ground`, with `Pellet`, ghosts and `Player` on them. |
| `collectionsByContent` | Lists and maps by their elements, sorted when unordered: without it the nodes of the hash maps show identity hash codes, and the same level gives a different state at every run. |
| `detectCycles` | `Level` → `observers` → `SinglePlayerGame` → `level` is written as `@cycle:Level` instead of a second copy of the level. |
| `skipEmptyContainers` | 300 of the 483 squares of the default board (walls, empty corridors) have no occupant at the start of the game, and more once the pellets are eaten: their empty `occupants` list is not written. |
| `skipStaticFields`, `skipInstrumentationFields` | Constants and the `$$crij...` fields of CROCHET are not state of the game. |
| `excludedPackages`, `excludedFields` | Executors of the ghosts, sprites, images: they change with time (e.g. `lastUpdate` of the animations), not with the game, so without them the same level gives different states; `Square.neighbours`, which repeats the board (about 93,000 characters instead of 18,500 on the default board). |

The log lines of the Governance Manager show the beginning of the state, its length and a hash: equal
hashes are equal states. To compare the two state carvers on small dummy objects:

```bash
mvn test -pl groucho-lab -Dtest=StateCarverComparisonTest -DfailIfNoTests=false
# every case prints the state of the two state carvers; the oracles are in the test
```

### The LSH server

1. In a first terminal, from the repository root, start the LSH server and leave it running (Ctrl+C
   stops it). Only the first time, or after a change to the server, add `build`:

   ```bash
   ./groucho-lsh-rest/lsh-rest-server.sh build
   ./groucho-lsh-rest/lsh-rest-server.sh          # the next times
   ```

2. In a second terminal, from the repository root, start the game. It uses
   `testingConfPacmanGame.properties`, with the Governance Manager left uncommented there
   (`GovernanceManagerQueuedByHistory` queues the moves that arrive during a session, the others drop
   them), and appends to `groucho-lab/target/pacman-game.log`:

   ```bash
   mvn -PpacmanGameProfile verify -pl groucho-lab
   ```

The server keeps the known states in `bucket.data` and `count.data`, also after a restart: in a second
game the states already seen activate no session. To start from an empty history (this **deletes**
the known states), with the server running:

```bash
curl -X PUT http://localhost:8080/groucho-state-observer/reset
```

### Debugging the game

The game JVM is started by exec-maven-plugin, so `mvnDebug` does not help (it debugs Maven). Replace
the property `pacman.game.jvmDebug` (by default a harmless `-Dpacman.game.debug=off`) with the JDWP
agent:

```bash
# first terminal, from the repository root: the LSH server (without it no session is activated)
./groucho-lsh-rest/lsh-rest-server.sh

# second terminal, from the repository root: the game with testingConfPacmanGame.properties
# (the configuration of pacmanGameProfile) and the debugger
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
| `AbstractGovernanceManager.java:95`, `checkActivation(context)` | The lock was free: here `GovernanceManagerBasic` carves the state of the `Level` and asks the LSH server whether it is new. |
| `AbstractGovernanceManager.java:121`, `... skipped` | The state was already known: no session. |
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
