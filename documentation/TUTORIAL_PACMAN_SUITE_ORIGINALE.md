# Tutorial: giocare a JPacman con le sessioni in-vivo che eseguono i test originali

Obiettivo: giocare una partita di JPacman sotto GROUCHO e, a ogni sessione in-vivo, eseguire sullo
stato vivo del gioco **i test JUnit già scritti dagli autori di jpacman-framework**, invece di una
suite nuova. Il tutto si lancia con un profilo Maven dedicato, `pacmanGameProfile`.

È il passo successivo a `TUTORIAL_PACMAN.md`. Lì la sessione in-vivo esegue `InVivoLiveGameSuite`,
una suite scritta apposta per groucho-lab. Qui si riusano i test originali di JPacman, come per
OSCache si riusa `LRUCacheTest`:

| Elemento | OSCache | JPacman (questo tutorial) |
|---|---|---|
| Suite originale | `ch.usi.precrime.lrucache.LRUCacheTest` | `SquareTest`, `BoardTest`, `OccupantTest` di jpacman-framework |
| Dove sta la suite | dipendenza Maven | jar `jpacman-framework-8.1.1-tests.jar` nel repository `data-local` |
| Come si inietta lo stato vivo | `ConfigurableLRUCacheUnitTest.updateLRUCache(cache)` | il runner `JPacmanOriginalSuite` scrive l'oggetto vivo nel campo del test |
| Classe in-vivo | `LRUCacheInvivoTestClass` | `PacmanOriginalSuiteInvivoTestClass` |
| Isolamento tra un test e l'altro | `RuntimeEnvironmentShield` (checkpoint/rollback) | `RuntimeEnvironmentShield` (checkpoint/rollback) |
| Come si esegue | profilo `osCacheExperimentsProfile` | profilo `pacmanGameProfile` |

Tutti i percorsi sono relativi alla radice del repository (`~/tesi/groucho`), salvo dove indicato.
Spunta ogni casella man mano che completi il passo.

---

## 0. Prerequisiti

- [ ] Sei sul branch `feature/pacman`, con `TUTORIAL_PACMAN.md` già completato: in `groucho-lab`
  esistono il package `demoPacman`, il jar di JPacman in `src/test/resources/libs` e il profilo
  `pacmanProfile`.
  ```bash
  cd ~/tesi/groucho
  git switch feature/pacman
  git status            # nessun file modificato (documentation/ può comparire come non tracciato)
  ```
- [ ] La shell usa il JDK 8:
  ```bash
  export JAVA_HOME=/usr/lib/jvm/java-8-openjdk-amd64
  export PATH=$JAVA_HOME/bin:$PATH
  java -version         # deve mostrare 1.8
  ```
- [ ] La build completa di groucho è già stata eseguita almeno una volta (`mvn clean install`).
  Ricorda che durante la build di `groucho-lsh-rest` la **porta 8080 deve essere libera**: se il
  server degli esperimenti è acceso, la build fallisce con
  `Failed to connect to MBean server at port 9001`.
- [ ] Esiste il jar con i **test** di JPacman. Il pom di jpacman-framework lo crea già
  (`maven-jar-plugin`, goal `test-jar`):
  ```bash
  ls ~/tesi/jpacman-framework/target/jpacman-framework-8.1.1-tests.jar
  ```
  Se manca:
  ```bash
  (cd ~/tesi/jpacman-framework && mvn clean install -DskipTests)
  ```

---

## 1. Quali test originali si possono riusare

Un test originale si può eseguire sullo stato vivo solo se il suo **oracolo vale su qualunque
stato**, non solo sulla fixture che il test si costruisce da sé. I test di jpacman-framework tengono
l'oggetto sotto test in un campo, creato da zero nel `@BeforeEach` o nell'inizializzazione del
campo. L'idea è: non chiamare il `@BeforeEach`, scrivere nel campo l'oggetto vivo e invocare i
metodi `@Test`.

| Classe originale | Campo dove va l'oggetto vivo | Test riusati | Test esclusi e perché |
|---|---|---|---|
| `board.SquareTest` | `square` ← casella dell'unità che si muove | `testOccupy`, `testLeave`, `testOrder` | nessuno: gli oracoli (`contains`, `doesNotContain`, `containsSequence`) valgono anche se la casella ha già occupanti |
| `board.BoardTest` | `board` ← tavola del livello, `grid` ← sua griglia privata | `testSquareAt` con le 3 righe del `@CsvSource` | `verifyWidth`, `verifyHeight`: confrontano con le costanti 2 e 3 della fixture |
| `board.OccupantTest` | `unit` ← unità che si muove (fantasma o Pac-Man) | `testOccupy`, `testReoccupy` | `noStartSquare`: si aspetta un'unità mai piazzata |
| `level.LevelTest` | — | nessuno | usa un livello di mock; `start`/`stop` sul livello vivo avvierebbero e fermerebbero i thread dei fantasmi |
| `npc.ghost.NavigationTest`, `board.BoardFactoryTest`, `sprite.SpriteTest` | — | nessuno | costruiscono mappe e oggetti propri: non guardano mai lo stato vivo |

In totale ogni sessione esegue **8 test originali** (3 + 3 + 2) senza modificarne il codice.

> Per riusare anche i test esclusi servirebbe una versione "configurabile" che riscrive gli oracoli
> rispetto allo stato vivo, come fa `ConfigurableLRUCacheUnitTest` per OSCache. Quella è una
> riscrittura e non rientra in questo tutorial.

---

## 2. Installare il jar dei test di JPacman in `resources`

Come per il jar principale, il jar dei test va nel repository Maven locale del modulo
(`data-local`), con **classifier** `tests`.

- [ ] Installa il jar:
  ```bash
  mvn install:install-file \
    -Dfile=$HOME/tesi/jpacman-framework/target/jpacman-framework-8.1.1-tests.jar \
    -DgroupId=nl.tudelft.jpacman \
    -DartifactId=jpacman-framework \
    -Dversion=8.1.1 \
    -Dclassifier=tests \
    -Dpackaging=jar \
    -DgeneratePom=false \
    -DlocalRepositoryPath=groucho-lab/src/test/resources/libs \
    -DcreateChecksum=true
  ```
  `-DgeneratePom=false` perché il pom di `jpacman-framework 8.1.1` è già installato.
- [ ] Controlla i file:
  ```bash
  find groucho-lab/src/test/resources/libs/nl -name '*tests*'
  ```
  Output atteso:
  ```
  .../8.1.1/jpacman-framework-8.1.1-tests.jar
  .../8.1.1/jpacman-framework-8.1.1-tests.jar.md5
  .../8.1.1/jpacman-framework-8.1.1-tests.jar.sha1
  ```
  Risultano modificati anche `maven-metadata-local.xml` e i suoi checksum: è normale.

> Il jar dei test contiene anche il package `nl.tudelft.jpacman.invivo` del repository
> jpacman-framework. Non dà fastidio: qui si usano solo le classi di `nl.tudelft.jpacman.board`.

---

## 3. Il runner dei test originali: `JPacmanOriginalSuite`

Il runner prende il nome di una classe di test originale, la mappa "campo → oggetto vivo" e l'elenco
dei test esclusi, poi:

1. crea un'istanza della classe di test (classe e costruttore sono package-private: serve
   `setAccessible`);
2. scrive gli oggetti vivi nei campi, anche se sono `final` (in Java 8 la riflessione lo permette);
3. invoca ogni metodo `@Test` e, per i `@ParameterizedTest`, ogni riga del `@CsvSource`;
4. stampa `PASS` o `FAIL` per ogni test.

Due scelte importanti:

- **JUnit 5 e AssertJ sono nominati solo come stringhe** (`Class.forName`). Le dipendenze di test di
  JPacman vengono aggiunte solo dentro `pacmanGameProfile` (passo 6), quindi la build di default non
  le vede: se il runner le importasse, `mvn clean install` non compilerebbe più.
- **Isolamento**: JUnit crea una fixture nuova per ogni test, qui invece tutti i test lavorano sugli
  stessi oggetti vivi. Prima di ogni test si fa un checkpoint CROCHET e subito dopo un rollback,
  così ogni test parte dallo stato catturato. Il checkpoint si fa con
  `RuntimeEnvironmentShield.applyCheckpointOnContext`, cioè con **una sola versione per tutti gli
  oggetti vivi** che i test toccano (vedi il passo 9 per cosa succede altrimenti).

- [ ] Crea `groucho-lab/src/test/java/it/cnr/iasi/saks/groucho/demoPacman/JPacmanOriginalSuite.java`
  (con l'intestazione di licenza GPL degli altri file):
  ```java
  package it.cnr.iasi.saks.groucho.demoPacman;

  import java.lang.annotation.Annotation;
  import java.lang.reflect.Constructor;
  import java.lang.reflect.Field;
  import java.lang.reflect.InvocationTargetException;
  import java.lang.reflect.Method;
  import java.util.Arrays;
  import java.util.Collections;
  import java.util.HashSet;
  import java.util.Map;
  import java.util.Set;

  import it.cnr.iasi.saks.groucho.common.Context;
  import it.cnr.iasi.saks.groucho.isolation.RuntimeEnvironmentShield;

  /**
   * Runs the original JUnit 5 tests of jpacman-framework (jar with classifier "tests") on the live
   * objects of a game, without rewriting them.
   *
   * Each original test class keeps the object under test in a field that its @BeforeEach builds from
   * scratch. Here @BeforeEach is not called: the field is set to the live object captured by the
   * in-vivo session, then the @Test methods (and the @ParameterizedTest ones with a @CsvSource) are
   * invoked by reflection. Only the tests whose oracle holds on any state can be reused this way; the
   * others are listed as excluded by the caller, with the reason.
   *
   * Isolation: like the fresh fixture that JUnit builds for every test, each test starts from the
   * captured state. A CROCHET checkpoint is applied to the live objects of an isolation Context before
   * the test and rolled back right after it (one version for all of them, as groucho-core does for the
   * session), so the changes of a test are undone before the next one runs. The Context must hold
   * every live object that the tests change directly: CROCHET does not restore an object reached only
   * through another one.
   *
   * JUnit 5 and AssertJ are needed only at run time (dependencies of the pacmanGameProfile): this
   * class refers to them by name, so it compiles in the default build too.
   */
  public class JPacmanOriginalSuite {

  	private static final String TAG = "[OriginalSuite] ";

  	private static final String TEST = "org.junit.jupiter.api.Test";
  	private static final String PARAMETERIZED_TEST = "org.junit.jupiter.params.ParameterizedTest";
  	private static final String CSV_SOURCE = "org.junit.jupiter.params.provider.CsvSource";

  	/** Outcomes of all the original tests run so far in this JVM. */
  	private static int passed;
  	private static int failed;

  	/**
  	 * Runs the tests of one original test class on live objects.
  	 *
  	 * @param testClassName fully qualified name of the original test class
  	 * @param liveFields    field of the test class -&gt; live object to put in it
  	 * @param excluded      names of the test methods not to run (their oracle depends on the fixture)
  	 */
  	public void run(String testClassName, Map<String, Object> liveFields, Set<String> excluded) {
  		this.run(testClassName, liveFields, excluded, null);
  	}

  	/**
  	 * Like {@link #run(String, Map, Set)}, undoing the changes of every test with a CROCHET
  	 * checkpoint/rollback on the objects of the isolation Context.
  	 *
  	 * @param isolation the live objects to checkpoint around every test, or null for no isolation
  	 */
  	public void run(String testClassName, Map<String, Object> liveFields, Set<String> excluded, Context isolation) {
  		try {
  			Class<?> testClass = Class.forName(testClassName);
  			Class<? extends Annotation> test = annotation(TEST);
  			Class<? extends Annotation> parameterizedTest = annotation(PARAMETERIZED_TEST);

  			for (Method method : testClass.getDeclaredMethods()) {
  				if (excluded.contains(method.getName())) {
  					continue;
  				}
  				if (method.isAnnotationPresent(test)) {
  					this.isolated(testClass, method, liveFields, new Object[0], isolation);
  				} else if (method.isAnnotationPresent(parameterizedTest)) {
  					for (Object[] arguments : csvArguments(method)) {
  						this.isolated(testClass, method, liveFields, arguments, isolation);
  					}
  				}
  			}
  		} catch (ReflectiveOperationException e) {
  			throw new IllegalStateException("Cannot run " + testClassName + " (is the pacmanGameProfile active?)", e);
  		}
  	}

  	/** Runs one test between a checkpoint and a rollback of the isolation Context (if not null). */
  	private void isolated(Class<?> testClass, Method method, Map<String, Object> liveFields, Object[] arguments,
  			Context isolation) throws ReflectiveOperationException {
  		if (isolation == null) {
  			this.invoke(testClass, method, liveFields, arguments);
  			return;
  		}
  		RuntimeEnvironmentShield shield = new RuntimeEnvironmentShield();
  		shield.applyCheckpointOnContext(isolation);
  		try {
  			this.invoke(testClass, method, liveFields, arguments);
  		} finally {
  			shield.applyRollbackOnContext(isolation);
  		}
  	}

  	/** One run of an original test: new instance, live objects in its fields, test method invoked. */
  	private void invoke(Class<?> testClass, Method method, Map<String, Object> liveFields, Object[] arguments)
  			throws ReflectiveOperationException {
  		String name = testClass.getSimpleName() + "." + method.getName()
  				+ (arguments.length == 0 ? "" : Arrays.toString(arguments));
  		Object instance = newInstance(testClass);
  		for (Map.Entry<String, Object> entry : liveFields.entrySet()) {
  			Field field = testClass.getDeclaredField(entry.getKey());
  			field.setAccessible(true);
  			field.set(instance, entry.getValue());
  		}
  		method.setAccessible(true);
  		try {
  			method.invoke(instance, arguments);
  			record(true);
  			System.out.println(TAG + "PASS " + name);
  		} catch (InvocationTargetException e) {
  			record(false);
  			System.out.println(TAG + "FAIL " + name + " - " + e.getCause());
  		}
  	}

  	/** The original test classes and their constructors are package-private. */
  	private static Object newInstance(Class<?> testClass) throws ReflectiveOperationException {
  		Constructor<?> constructor = testClass.getDeclaredConstructor();
  		constructor.setAccessible(true);
  		return constructor.newInstance();
  	}

  	/** The rows of the @CsvSource of a parameterized test, converted to the types of its parameters. */
  	private static Object[][] csvArguments(Method method) throws ReflectiveOperationException {
  		Class<? extends Annotation> csvSource = annotation(CSV_SOURCE);
  		Annotation source = method.getAnnotation(csvSource);
  		if (source == null) {
  			return new Object[0][];
  		}
  		String[] rows = (String[]) csvSource.getMethod("value").invoke(source);
  		Class<?>[] types = method.getParameterTypes();
  		Object[][] arguments = new Object[rows.length][];
  		for (int row = 0; row < rows.length; row++) {
  			String[] values = rows[row].split(",");
  			arguments[row] = new Object[types.length];
  			for (int i = 0; i < types.length; i++) {
  				arguments[row][i] = convert(values[i].trim(), types[i]);
  			}
  		}
  		return arguments;
  	}

  	private static Object convert(String value, Class<?> type) {
  		if (type == int.class) {
  			return Integer.valueOf(value);
  		}
  		if (type == long.class) {
  			return Long.valueOf(value);
  		}
  		if (type == boolean.class) {
  			return Boolean.valueOf(value);
  		}
  		return value;
  	}

  	@SuppressWarnings("unchecked")
  	private static Class<? extends Annotation> annotation(String name) throws ClassNotFoundException {
  		return (Class<? extends Annotation>) Class.forName(name);
  	}

  	/** @return the given method names as a set, to list the excluded tests */
  	public static Set<String> excluding(String... methodNames) {
  		return Collections.unmodifiableSet(new HashSet<String>(Arrays.asList(methodNames)));
  	}

  	private static synchronized void record(boolean pass) {
  		if (pass) {
  			passed++;
  		} else {
  			failed++;
  		}
  	}

  	/** @return the outcomes so far: { passed, failed } */
  	public static synchronized int[] outcomes() {
  		return new int[] { passed, failed };
  	}
  }
  ```

---

## 4. La classe in-vivo: `PacmanOriginalSuiteInvivoTestClass`

È la classe che GROUCHO chiama quando la sessione si attiva su `Level.move(Unit, Direction)`.
Dal `Context` prende il livello (oggetto instrumentato) e l'unità che sta per muoversi (primo
riferimento), poi lancia i tre gruppi di test originali.

Tre dettagli, tutti necessari (il passo 9 racconta cosa succede senza):

- **Lock delle mosse**: i fantasmi si muovono su thread propri. Tenere il `moveLock` privato del
  `Level` blocca ogni mossa finché i test sono in corso.
- **Thread di Swing**: i test mettono sulla tavola viva unità finte (mock di Mockito, `BasicUnit`)
  che non hanno uno sprite. Se la finestra si ridisegna in quel momento, `BoardPanel.render` va in
  `NullPointerException`. Eseguendo i test sul thread di Swing (`SwingUtilities.invokeAndWait`), la
  finestra non può ridisegnarsi finché i test non sono finiti e le loro modifiche annullate.
- **Contesto di isolamento**: contiene livello, unità che si muove, sua casella e tavola, cioè
  tutti gli oggetti che i test modificano direttamente.

- [ ] Crea `groucho-lab/src/test/java/it/cnr/iasi/saks/groucho/demoPacman/PacmanOriginalSuiteInvivoTestClass.java`:
  ```java
  package it.cnr.iasi.saks.groucho.demoPacman;

  import java.lang.reflect.Field;
  import java.util.ArrayList;
  import java.util.Arrays;
  import java.util.HashMap;
  import java.util.Map;

  import javax.swing.SwingUtilities;

  import it.cnr.iasi.saks.groucho.common.Context;
  import nl.tudelft.jpacman.board.Board;
  import nl.tudelft.jpacman.board.Square;
  import nl.tudelft.jpacman.board.Unit;
  import nl.tudelft.jpacman.level.Level;

  /**
   * In-vivo test class of demoPacman/model-original-suite.json: when the session is activated on
   * Level.move(Unit, Direction), it runs the original tests of jpacman-framework on the live game
   * through {@link JPacmanOriginalSuite}.
   *
   * Live objects given to the original tests:
   * <ul>
   * <li>SquareTest.square: the square of the unit that is about to move;</li>
   * <li>OccupantTest.unit: the unit that is about to move (a ghost or the player);</li>
   * <li>BoardTest.board and BoardTest.grid: the board of the level and its grid of squares.</li>
   * </ul>
   * Excluded tests: the ones whose oracle is bound to the fixture of the original test
   * (OccupantTest.noStartSquare expects a unit that was never placed, BoardTest.verifyWidth and
   * verifyHeight expect the 2x3 board of the fixture). LevelTest, NavigationTest, BoardFactoryTest
   * and SpriteTest are not run: they build their own objects (mocks or new maps) and never look at
   * the live state, and LevelTest would start and stop the live level.
   *
   * The changes made by each test (mock units put on the live square, the live unit moved to another
   * square) are undone by a CROCHET rollback right after the test, on the level, the moving unit, its
   * square and the board. The tests run on the Swing thread, holding the move lock of the level: the
   * window does not repaint and no unit moves while a test is running.
   */
  public class PacmanOriginalSuiteInvivoTestClass {

  	public boolean invivoTestMethod(final Context c) throws Exception {
  		final Level level = (Level) c.getInstrumentedObject();
  		final Unit mover = (Unit) c.getOtherReferencesInContext().get(0);

  		Runnable session = new Runnable() {
  			@Override
  			public void run() {
  				// the ghosts move on their own threads: holding the lock of Level.move keeps the level still
  				synchronized (moveLock(level)) {
  					runOriginalTests(level, mover, c.getOtherReferencesInContext().get(1));
  				}
  			}
  		};
  		// On the Swing thread the window cannot repaint while a test has put its fake units
  		// (mocks, BasicUnit without a sprite) on the live board
  		if (SwingUtilities.isEventDispatchThread()) {
  			session.run();
  		} else {
  			SwingUtilities.invokeAndWait(session);
  		}
  		return true;
  	}

  	private static void runOriginalTests(Level level, Unit mover, Object direction) {
  		if (!mover.hasSquare()) {
  			return;
  		}
  		Square square = mover.getSquare();
  		Board board = level.getBoard();
  		System.out.println("[demoPacman] original suite on " + mover.getClass().getSimpleName() + " moving " + direction);

  		// every test starts from the captured state: its changes are rolled back on all the live
  		// objects that the tests change directly
  		Context isolation = new Context(level, Level.class.getName(), "move", null, null);
  		isolation.setOtherReferencesInContext(new ArrayList<Object>(Arrays.asList(mover, square, board)));

  		JPacmanOriginalSuite suite = new JPacmanOriginalSuite();
  		suite.run("nl.tudelft.jpacman.board.SquareTest", fields("square", square),
  				JPacmanOriginalSuite.excluding(), isolation);
  		suite.run("nl.tudelft.jpacman.board.BoardTest", fields("board", board, "grid", grid(board)),
  				JPacmanOriginalSuite.excluding("verifyWidth", "verifyHeight"), isolation);
  		suite.run("nl.tudelft.jpacman.board.OccupantTest", fields("unit", mover),
  				JPacmanOriginalSuite.excluding("noStartSquare"), isolation);

  		int[] outcomes = JPacmanOriginalSuite.outcomes();
  		System.out.println("[demoPacman] original tests so far: passed=" + outcomes[0] + " failed=" + outcomes[1]);
  	}

  	private static Map<String, Object> fields(Object... namesAndValues) {
  		Map<String, Object> fields = new HashMap<String, Object>();
  		for (int i = 0; i < namesAndValues.length; i += 2) {
  			fields.put((String) namesAndValues[i], namesAndValues[i + 1]);
  		}
  		return fields;
  	}

  	/** @return the private grid of the board, the one BoardTest compares squareAt with */
  	private static Square[][] grid(Board board) {
  		return (Square[][]) privateField(Board.class, "board", board);
  	}

  	/** @return the private lock that Level.move holds while it moves a unit */
  	private static Object moveLock(Level level) {
  		return privateField(Level.class, "moveLock", level);
  	}

  	private static Object privateField(Class<?> owner, String name, Object instance) {
  		try {
  			Field field = owner.getDeclaredField(name);
  			field.setAccessible(true);
  			return field.get(instance);
  		} catch (ReflectiveOperationException e) {
  			throw new IllegalStateException(e);
  		}
  	}
  }
  ```

> **Perché `invokeAndWait` non va in deadlock.** La chiamata alla sessione è iniettata all'inizio di
> `Level.move`, prima del suo blocco `synchronized (moveLock)`: il thread del fantasma che aspetta
> il thread di Swing non tiene il lock. Se il thread di Swing è fermo su `Level.move` per una mossa
> da tastiera, la completa, rilascia il lock e poi esegue i test. Se la sessione parte proprio dal
> thread di Swing (mossa di Pac-Man da tastiera), i test girano lì direttamente.

---

## 5. JSON dei metodi da annotare e configurazione

Si usa un JSON e un `.properties` separati da quelli della demo esistente: `pacmanProfile` e
`demo-pacman-gui.sh` continuano a funzionare come prima.

- [ ] Crea `groucho-lab/src/test/resources/demoPacman/model-original-suite.json`. Basta
  `Level.move`: è lì che passano tutte le mosse, di Pac-Man e dei fantasmi.
  ```json
  {
    "lst" : [ {
      "className" : "nl.tudelft.jpacman.level.Level",
      "methodName" : "move",
      "annotation" : {
        "invivoTestClass" : "it.cnr.iasi.saks.groucho.demoPacman.PacmanOriginalSuiteInvivoTestClass",
        "invivoTest" : "invivoTestMethod",
        "carvingDepth" : 1,
        "pauseOtherThreads" : false
      }
    } ]
  }
  ```
- [ ] Crea `groucho-lab/src/test/resources/demoPacman/testingConfPacmanOriginalSuite.properties`:
  ```properties
  # Configuration of the game with the original JPacman tests (profile pacmanGameProfile of groucho-lab)

  # JSON with the methods to annotate: it is read from the CLASSPATH (target/test-classes), not from the filesystem
  groucho.lab.intrument.jsonFile=demoPacman/model-original-suite.json

  # The in-vivo session is activated with a configurable probability (argument of PacmanGuiMain)
  groucho.governance.manager.class=it.cnr.iasi.saks.groucho.performanceOverheadTest.TestGovernanceManager_ActivationWithProbability

  # Packages that the agents must not transform: the ones of testingConfPacman.properties, plus the libraries
  # used only by the original JPacman tests (Mockito's ByteBuddy and Objenesis, AssertJ, JUnit 5, opentest4j).
  # The mock classes that Mockito generates at run time (e.g. nl/tudelft/jpacman/board/Unit$MockitoMock$...)
  # cannot be excluded without excluding JPacman itself: groucho-core logs "java.io.IOException: Class not found"
  # for each of them and goes on.
  groucho.transformer.disable.classesList=org/objectweb/asm,com/fasterxml/jackson,org/apache/log4j,javax,org/mockito,com/sun,org/apache/commons/logging,org/jacoco,com/google,net/bytebuddy,org/objenesis,org/assertj,org/junit,org/opentest4j,org/apiguardian
  ```

---

## 6. Il profilo `pacmanGameProfile`

Il profilo fa tre cose:

1. **Aggiunge le dipendenze dei test originali** (jar `tests` di JPacman, JUnit 5 api e params,
   AssertJ) **solo quando è attivo**. Le versioni sono quelle del pom di jpacman-framework.
   Mockito c'è già in groucho-lab (3.3.3, compatibile con le chiamate `mock(...)` dei test).
2. **Salta i test** di groucho-lab (`skipTests`): il profilo serve solo a giocare.
3. **Avvia la partita** con `exec-maven-plugin` sulla JRE di CROCHET, con gli stessi tre agent di
   `demo-pacman-gui.sh`. L'esecuzione è nella fase `integration-test`, cioè dopo `package`: il jar
   di groucho-lab, che è uno degli agent, esiste già. `<classpath/>` passa a Java tutto il classpath
   di test calcolato da Maven, comprese le dipendenze del profilo.

Tre proprietà si possono cambiare da riga di comando con `-D`:

| Proprietà | Default | A cosa serve |
|---|---|---|
| `pacman.game.probability` | `0.1` | probabilità di attivare la sessione a ogni mossa |
| `pacman.game.mainClass` | `...demoPacman.PacmanGuiMain` | classe che avvia la partita (vedi passo 7 per la partita automatica) |
| `pacman.game.config` | `.../demoPacman/testingConfPacmanOriginalSuite.properties` | configurazione di GROUCHO |

- [ ] In `groucho-lab/pom.xml`, dentro `<profiles>`, subito **dopo** la chiusura di
  `pacmanProfile` (`</profile>`) e prima di `<!--  -->` + `<profile><id>jacocoCoverageExperimentProfile</id>`,
  aggiungi:
  ```xml
  		<!-- JPacman game with in-vivo sessions that run the ORIGINAL tests of jpacman-framework
  		     (jar with classifier "tests") on the live game. It opens the game window and waits until
  		     it is closed. Run it from the repository root:
  		       mvn -PpacmanGameProfile verify -pl groucho-lab [-Dpacman.game.probability=0.3]
  		     (see src/test/resources/demoPacman/README.md) -->
  		<profile>
  			<id>pacmanGameProfile</id>
  			<activation>
  				<activeByDefault>false</activeByDefault>
  			</activation>
  			<properties>
  				<!-- no unit or integration tests: this profile only plays the game -->
  				<skipTests>true</skipTests>
  				<!-- activation probability of the in-vivo session, passed to the main class -->
  				<pacman.game.probability>0.1</pacman.game.probability>
  				<pacman.game.mainClass>it.cnr.iasi.saks.groucho.demoPacman.PacmanGuiMain</pacman.game.mainClass>
  				<pacman.game.config>${basedir}/src/test/resources/demoPacman/testingConfPacmanOriginalSuite.properties</pacman.game.config>
  			</properties>
  			<!-- needed only to run the original tests: outside this profile the default build does not see them -->
  			<dependencies>
  				<dependency>
  					<groupId>nl.tudelft.jpacman</groupId>
  					<artifactId>jpacman-framework</artifactId>
  					<version>8.1.1</version>
  					<classifier>tests</classifier>
  					<scope>test</scope>
  				</dependency>
  				<dependency>
  					<groupId>org.junit.jupiter</groupId>
  					<artifactId>junit-jupiter-api</artifactId>
  					<version>5.1.1</version>
  					<scope>test</scope>
  				</dependency>
  				<dependency>
  					<groupId>org.junit.jupiter</groupId>
  					<artifactId>junit-jupiter-params</artifactId>
  					<version>5.1.1</version>
  					<scope>test</scope>
  				</dependency>
  				<dependency>
  					<groupId>org.assertj</groupId>
  					<artifactId>assertj-core</artifactId>
  					<version>3.9.1</version>
  					<scope>test</scope>
  				</dependency>
  			</dependencies>
  			<build>
  				<plugins>
  					<plugin>
  						<groupId>org.codehaus.mojo</groupId>
  						<artifactId>exec-maven-plugin</artifactId>
  						<version>1.6.0</version>
  						<executions>
  							<execution>
  								<id>pacman-game</id>
  								<!-- after package: the groucho-lab jar is one of the agents -->
  								<phase>integration-test</phase>
  								<goals>
  									<goal>exec</goal>
  								</goals>
  								<configuration>
  									<executable>${groucho-crochet.build.directory}/jre-inst/bin/java</executable>
  									<classpathScope>test</classpathScope>
  									<arguments>
  										<argument>-Xmx4G</argument>
  										<argument>-agentpath:${groucho-crochet.build.directory}/libtagging.so</argument>
  										<argument>-javaagent:${groucho-crochet.build.directory}/${groucho-crochet.build.finalName}.jar</argument>
  										<argument>-Xbootclasspath/p:${groucho-crochet.build.directory}/${groucho-crochet.build.finalName}.jar</argument>
  										<argument>-javaagent:${groucho-lab.build.directory}/${groucho-lab.build.finalName}.jar</argument>
  										<argument>-javaagent:${groucho-core.build.directory}/${groucho-core.build.finalName}.jar</argument>
  										<argument>-Xbootclasspath/p:${groucho-core.build.directory}/${groucho-core.build.finalName}.jar:${groucho-core.build.directory}/asm-all-5.0.3.jar</argument>
  										<argument>-Dgroucho.config.file.location=${pacman.game.config}</argument>
  										<argument>-classpath</argument>
  										<classpath />
  										<argument>${pacman.game.mainClass}</argument>
  										<argument>${pacman.game.probability}</argument>
  									</arguments>
  								</configuration>
  							</execution>
  						</executions>
  					</plugin>
  				</plugins>
  			</build>
  		</profile>
  ```

> **Perché le dipendenze stanno nel profilo e non in `<dependencies>`.** Con JUnit 5 sul classpath
> di test, surefire potrebbe scegliere il provider JUnit Platform invece di quello JUnit 4 ed
> eseguire zero test di groucho-lab senza segnalarlo. Tenendole nel profilo, la build di default
> resta identica a prima.

---

## 7. (Consigliato) Partita automatica per le verifiche

Per controllare che tutto funzioni senza giocare a mano serve una partita che vada da sola.
`PacmanAutoplayMain` apre la finestra, avvia la partita, muove Pac-Man in una direzione casuale
(seed fisso, quindi sempre le stesse mosse) ogni 200 ms per 20 secondi, poi chiude e stampa il
totale dei test originali eseguiti.

- [ ] Crea `groucho-lab/src/test/java/it/cnr/iasi/saks/groucho/demoPacman/PacmanAutoplayMain.java`:
  ```java
  package it.cnr.iasi.saks.groucho.demoPacman;

  import java.util.Random;

  import it.cnr.iasi.saks.groucho.performanceOverheadTest.TestGovernanceManager_ActivationWithProbability;
  import nl.tudelft.jpacman.Launcher;
  import nl.tudelft.jpacman.board.Direction;
  import nl.tudelft.jpacman.game.Game;
  import nl.tudelft.jpacman.level.Player;

  /**
   * Plays a game by itself, to check the in-vivo sessions without playing by hand: it opens the
   * window, starts the game and moves Pac-Man in a random direction every {@value #MOVE_INTERVAL_MS} ms
   * for {@value #DURATION_MS} ms (or until the game ends), then closes the window and exits.
   *
   * Argument: the activation probability of the in-vivo session (default 0.1).
   * With the pacmanGameProfile: -Dpacman.game.mainClass=it.cnr.iasi.saks.groucho.demoPacman.PacmanAutoplayMain
   */
  public class PacmanAutoplayMain {

  	private static final float DEFAULT_PROBABILITY = 0.1f;
  	private static final long DURATION_MS = 20000;
  	private static final long MOVE_INTERVAL_MS = 200;
  	/** Fixed seed: the same moves of Pac-Man at every run. */
  	private static final long SEED = 42;

  	public static void main(String[] args) throws InterruptedException {
  		float probability = args.length > 0 ? Float.parseFloat(args[0]) : DEFAULT_PROBABILITY;
  		TestGovernanceManager_ActivationWithProbability.setActivationProbability(probability);
  		System.out.println("[demoPacman] autoplay, activation probability of the in-vivo session: " + probability);

  		Launcher launcher = new Launcher();
  		launcher.launch();
  		Game game = launcher.getGame();
  		Player player = game.getPlayers().get(0);
  		Direction[] directions = Direction.values();
  		Random random = new Random(SEED);

  		game.start();
  		long end = System.currentTimeMillis() + DURATION_MS;
  		while (game.isInProgress() && System.currentTimeMillis() < end) {
  			game.move(player, directions[random.nextInt(directions.length)]);
  			Thread.sleep(MOVE_INTERVAL_MS);
  		}
  		game.stop();
  		launcher.dispose();

  		int[] outcomes = JPacmanOriginalSuite.outcomes();
  		System.out.println("[demoPacman] autoplay over: original tests passed=" + outcomes[0] + " failed=" + outcomes[1]);
  		System.exit(0);
  	}
  }
  ```

---

## 8. Verifiche

### 8a. La build di default non è cambiata

- [ ] Senza profilo, i sorgenti di test compilano anche senza JUnit 5 e AssertJ:
  ```bash
  mvn -q -o test-compile -pl groucho-lab && echo OK
  ```
  Deve stampare `OK`.

### 8b. Partita automatica con il profilo

- [ ] Lancia la partita automatica con una probabilità alta, così le sessioni sono tante:
  ```bash
  mvn -PpacmanGameProfile verify -pl groucho-lab \
    -Dpacman.game.probability=0.3 \
    -Dpacman.game.mainClass=it.cnr.iasi.saks.groucho.demoPacman.PacmanAutoplayMain \
    > groucho-lab/target/pacman-game.log 2>&1
  ```
  Si apre la finestra di JPacman, la partita va da sola per 20 secondi e si chiude.
- [ ] Conta gli esiti:
  ```bash
  grep -E '\[OriginalSuite\]|autoplay over|Exception in thread|BUILD' groucho-lab/target/pacman-game.log \
    | sort | uniq -c | sort -rn
  ```
  Risultato atteso (i numeri dipendono da quante sessioni si attivano; con `p=0.3` sono alcune
  decine):
  ```
       33 [OriginalSuite] PASS SquareTest.testOrder
       33 [OriginalSuite] PASS SquareTest.testOccupy
       33 [OriginalSuite] PASS SquareTest.testLeave
       33 [OriginalSuite] PASS OccupantTest.testReoccupy
       33 [OriginalSuite] PASS OccupantTest.testOccupy
       33 [OriginalSuite] PASS BoardTest.testSquareAt[1, 2]
       33 [OriginalSuite] PASS BoardTest.testSquareAt[0, 1]
       33 [OriginalSuite] PASS BoardTest.testSquareAt[0, 0]
        1 [demoPacman] autoplay over: original tests passed=264 failed=0
        1 [INFO] BUILD SUCCESS
  ```
  Controlla tre cose: tutti i test sono `PASS`, il totale finale ha `failed=0` e **non** compare
  nessuna riga `Exception in thread`.
- [ ] Controlla che le sessioni abbiano riguardato sia Pac-Man sia i fantasmi:
  ```bash
  grep 'original suite on' groucho-lab/target/pacman-game.log | awk '{print $5}' | sort | uniq -c
  ```
  Devono comparire `Player` e almeno uno tra `Blinky`, `Pinky`, `Inky`, `Clyde`.

Nel log restano circa una ventina di righe `java.io.IOException: Class not found`: sono le classi
dei mock generate da Mockito, che groucho-core prova a leggere e salta (vedi il commento nel
`.properties`). Non sono errori della partita.

### 8c. Partita giocata a mano

- [ ] Lancia il profilo con i valori di default:
  ```bash
  mvn -PpacmanGameProfile verify -pl groucho-lab
  ```
  oppure con un'altra probabilità:
  ```bash
  mvn -PpacmanGameProfile verify -pl groucho-lab -Dpacman.game.probability=0.5
  ```
- [ ] Premi **Start** e gioca con le frecce. Nel terminale compaiono le righe
  `[demoPacman] original suite on ...` e `[OriginalSuite] PASS ...`.
- [ ] Chiudi la finestra: Maven termina con `BUILD SUCCESS`.

Durante una sessione il gioco si ferma per un istante: i test girano sul thread di Swing tenendo il
lock delle mosse.

---

## 9. Problemi incontrati costruendo il profilo (e perché il codice è fatto così)

Questi tre problemi sono comparsi davvero durante la prima prova. Vale la pena conoscerli, perché
mostrano i limiti del riuso di test scritti per una fixture su uno stato vivo.

| Sintomo | Causa | Soluzione adottata |
|---|---|---|
| `NullPointerException` in `BoardPanel.render` sul thread `AWT-EventQueue` | Mentre i test girano, la finestra si ridisegna e trova sulla tavola viva i mock e le `BasicUnit` messi dai test, che non hanno sprite | I test girano sul thread di Swing (`invokeAndWait`): la finestra non può ridisegnarsi finché le loro modifiche non sono annullate |
| `NullPointerException` in `Level.move` (riga 186) dopo la prima sessione, poi groucho-core resta bloccato su `Waiting: 0, InvivoReq: 1` | Il checkpoint per singolo test era applicato solo al `Level`. `OccupantTest.testOccupy` sposta l'unità viva su una `BasicSquare` isolata: il rollback del solo `Level` non ripristina l'unità, che resta su una casella senza vicine, e la mossa successiva trova `destination == null` | Il checkpoint si fa con `applyCheckpointOnContext` su livello, unità, casella e tavola insieme: CROCHET ripristina solo gli oggetti su cui è stato applicato il checkpoint, non quelli raggiunti attraverso di essi |
| `java.io.IOException: Class not found` su `...Unit$MockitoMock$...` | groucho-core prova a leggere il bytecode delle classi dei mock, generate in memoria da Mockito | Nessuna: l'errore è innocuo. Le classi delle librerie di test (ByteBuddy, AssertJ, JUnit) sono escluse nel `.properties` per ridurre il rumore e il costo |

---

## 10. Limiti di questa versione

- Si riusano solo i test con oracoli indipendenti dalla fixture: 8 test su 3 classi. Per gli altri
  (`LevelTest`, `NavigationTest`, `verifyWidth`/`verifyHeight`, `noStartSquare`) servirebbe una
  versione "configurabile" che riscrive gli oracoli rispetto allo stato vivo, come
  `ConfigurableLRUCacheUnitTest`.
- La sessione si attiva con una probabilità fissa (`TestGovernanceManager_ActivationWithProbability`).
  Per attivarla solo sugli stati nuovi servono i Governance Manager basati sulla storia (LSH), che
  esistono nel branch `feature/history-gm`.
- Tutti i test girano in una sola sessione per mossa e sul thread di Swing: con molti test il gioco
  rallenterebbe visibilmente.

---

## 11. Commit

- [ ] Controlla i file modificati e nuovi:
  ```bash
  git status --short
  ```
  Devono comparire:
  ```
   M groucho-lab/pom.xml
   M groucho-lab/src/test/resources/libs/nl/tudelft/jpacman/jpacman-framework/maven-metadata-local.xml
   M groucho-lab/src/test/resources/libs/nl/tudelft/jpacman/jpacman-framework/maven-metadata-local.xml.md5
   M groucho-lab/src/test/resources/libs/nl/tudelft/jpacman/jpacman-framework/maven-metadata-local.xml.sha1
  ?? groucho-lab/src/test/java/it/cnr/iasi/saks/groucho/demoPacman/JPacmanOriginalSuite.java
  ?? groucho-lab/src/test/java/it/cnr/iasi/saks/groucho/demoPacman/PacmanAutoplayMain.java
  ?? groucho-lab/src/test/java/it/cnr/iasi/saks/groucho/demoPacman/PacmanOriginalSuiteInvivoTestClass.java
  ?? groucho-lab/src/test/resources/demoPacman/model-original-suite.json
  ?? groucho-lab/src/test/resources/demoPacman/testingConfPacmanOriginalSuite.properties
  ?? groucho-lab/src/test/resources/libs/nl/tudelft/jpacman/jpacman-framework/8.1.1/jpacman-framework-8.1.1-tests.jar
  ?? groucho-lab/src/test/resources/libs/nl/tudelft/jpacman/jpacman-framework/8.1.1/jpacman-framework-8.1.1-tests.jar.md5
  ?? groucho-lab/src/test/resources/libs/nl/tudelft/jpacman/jpacman-framework/8.1.1/jpacman-framework-8.1.1-tests.jar.sha1
  ```
- [ ] Aggiungi e committa:
  ```bash
  git add groucho-lab/pom.xml \
    groucho-lab/src/test/java/it/cnr/iasi/saks/groucho/demoPacman \
    groucho-lab/src/test/resources/demoPacman \
    groucho-lab/src/test/resources/libs/nl
  git commit -m "Run the original JPacman tests in the in-vivo sessions of a game (pacmanGameProfile)"
  ```

---

## Problemi frequenti

| Sintomo | Causa e soluzione |
|---|---|
| `Could not resolve dependencies ... jpacman-framework:jar:tests:8.1.1` | Il jar dei test non è installato in `data-local`: ripeti il passo 2. Se lo reinstalli con la stessa versione, cancella anche `~/.m2/repository/nl/tudelft/jpacman`. |
| `IllegalStateException: Cannot run nl.tudelft.jpacman.board.SquareTest (is the pacmanGameProfile active?)` | La partita è stata avviata senza il profilo (per esempio con `demo-pacman-gui.sh` e la nuova configurazione): JUnit 5, AssertJ o il jar dei test non sono sul classpath. Usa `mvn -PpacmanGameProfile verify -pl groucho-lab`. |
| La finestra non si apre | La JVM non ha un display: su WSL serve WSLg (Windows 11) o un server X. |
| Nessuna riga `[OriginalSuite]` | Con `p` basso le sessioni sono rare: usa `-Dpacman.game.probability=0.5`. Se ancora nulla, controlla che `model-original-suite.json` sia in `groucho-lab/target/test-classes/demoPacman/`. |
| `exec-maven-plugin` fallisce con `Cannot run program ".../jre-inst/bin/java"` | Manca la JRE di CROCHET: esegui `mvn clean install` dalla radice. |
