# Tutorial: i profili JPacman di groucho-lab (`pacmanProfile` e `pacmanGameProfile`)

Obiettivo: giocare una partita di JPacman sotto GROUCHO e, **sulle mosse della partita** (con probabilità p), aprire
una sessione in-vivo che esegue **i test JUnit originali di jpacman-framework così come sono**, con
il motore di JUnit 5: ogni test si costruisce la sua fixture (`@BeforeEach`, mock, mappe nuove),
esattamente come con `mvn test` in jpacman-framework. Allo stato vivo non viene passato nulla: la
sessione è solo il momento della partita in cui i test girano. Tutto parte con un solo comando:

```bash
mvn -PpacmanGameProfile verify -pl groucho-lab
```

Il profilo avvia la classe principale del framework, `nl.tudelft.jpacman.Launcher`, sulla JRE di
CROCHET con i tre agent. Il Governance Manager è `TestGovernanceManager_ActivationWithProbability`,
lo stesso degli esperimenti OSCache.

Questo tutorial sostituisce `TUTORIAL_PACMAN_SUITE_ORIGINALE.md`, che descrive una versione
precedente con due difetti, un deadlock e un crash della JVM (vedi il passo 9).

| Elemento | OSCache | JPacman (questo tutorial) |
|---|---|---|
| Suite originale | `LRUCacheTest` | i test unitari di jpacman-framework (`board`, `level`, `npc.ghost`, `sprite`): 39 per sessione |
| Dove sta la suite | dipendenza Maven | jar `jpacman-framework-8.1.1-tests.jar` nel repository `data-local` |
| Come si inietta lo stato vivo | `ConfigurableLRUCacheUnitTest.updateLRUCache(cache)` | **non si inietta**: i test girano con la loro fixture, avviati dal JUnit Platform Launcher |
| Classe in-vivo | `LRUCacheInvivoTestClass` | `PacmanOriginalSuiteInvivoTestClass` |
| Governance Manager | `TestGovernanceManager_ActivationWithProbability` | lo stesso, **senza modifiche**: p è il valore del campo `probability` (0.5) |
| Come si esegue | profilo `osCacheExperimentsProfile` | profilo `pacmanGameProfile` |

### I due profili

In `groucho-lab/pom.xml` ci sono due profili per JPacman. Fanno cose diverse e si usano insieme: il
primo controlla che l'instrumentazione funzioni, il secondo gioca davvero la partita.

| | `pacmanProfile` (annotazioni) | `pacmanGameProfile` (partita in esecuzione) |
|---|---|---|
| Cosa fa | Verifica che groucho-lab annoti con `@TestableInVivo` i metodi di `model.json`. **Non gioca** | Apre la finestra di JPacman e, a ogni mossa, esegue i test originali in una sessione in-vivo |
| Comando | `mvn -PpacmanProfile verify -pl groucho-lab` | `mvn -PpacmanGameProfile verify -pl groucho-lab` |
| Come si esegue | `maven-failsafe-plugin` lancia `PacmanAnnotationTest_IT` | `exec-maven-plugin` lancia `nl.tudelft.jpacman.Launcher` |
| JSON | `demoPacman/model.json` (`Game.move`, `Level.move` → `PacmanInvivoTestClass`) | `demoPacman/model-original-suite.json` (`Level.move` → `PacmanOriginalSuiteInvivoTestClass`) |
| Configurazione | `demoPacman/testingConfPacman.properties` | `demoPacman/testingConfPacmanOriginalSuite.properties` |
| Esito atteso | `Tests run: 3, Failures: 0` e `BUILD SUCCESS` | partita giocata, `[demoPacman] original tests: found=39 passed=39 failed=0 ...`, `BUILD SUCCESS` alla chiusura |
| Stato nel repository | **già presente** (commit `c1759d4`, `TUTORIAL_PACMAN.md`) | **da costruire** con questo tutorial |
| Agent | CROCHET, groucho-lab, groucho-core (stessi tre, stessa JRE di CROCHET) | gli stessi |

Il passo 0b descrive e verifica `pacmanProfile`, senza modificarlo. I passi 2–7 costruiscono
`pacmanGameProfile`. Il passo 8 li verifica entrambi.

Cosa crei o modifichi, in ordine:

| Passo | File | Cosa fa |
|---|---|---|
| 2 | `groucho-lab/src/test/resources/libs/...-tests.jar` | il jar con i test originali di JPacman |
| 3 | — | (nessun file: la probabilità resta quella scritta nel Governance Manager) |
| 4 | — | (nessun file: il runner `JPacmanOriginalSuite` non serve più) |
| 5 | `groucho-lab/src/pacmanGame/java/.../demoPacman/PacmanOriginalSuiteInvivoTestClass.java` | la classe chiamata da GROUCHO a ogni sessione: avvia JUnit sui test originali |
| 6 | `groucho-lab/src/test/resources/demoPacman/model-original-suite.json` | quale metodo annotare (`Level.move`) |
| 6 | `groucho-lab/src/test/resources/demoPacman/testingConfPacmanOriginalSuite.properties` | Governance Manager, pacchetti esclusi |
| 7 | `groucho-lab/pom.xml` | il profilo `pacmanGameProfile`, che aggiunge anche la cartella `src/pacmanGame/java` |

Tutti i percorsi sono relativi alla radice del repository (`~/tesi/groucho`). Spunta ogni casella
quando completi il passo.

---

## 0. Prerequisiti

- [ ] Sei sul branch `feature/pacman` e `TUTORIAL_PACMAN.md` è già fatto: in `groucho-lab`
  esistono il package `demoPacman`, il jar di JPacman in `src/test/resources/libs` e il profilo
  `pacmanProfile`.
  ```bash
  cd ~/tesi/groucho
  git switch feature/pacman
  git status --short
  ```
- [ ] La shell usa il JDK 8 (CROCHET non compila con Java 11+). Ripeti questi due `export` in ogni
  terminale nuovo:
  ```bash
  export JAVA_HOME=/usr/lib/jvm/java-8-openjdk-amd64
  export PATH=$JAVA_HOME/bin:$PATH
  java -version         # deve mostrare 1.8
  ```
- [ ] La build completa è stata eseguita almeno una volta. Serve per la JRE di CROCHET in
  `groucho-crochet/target/jre-inst` e per i jar degli agent:
  ```bash
  ls groucho-crochet/target/jre-inst/bin/java groucho-core/target/groucho-core-1.0-SNAPSHOT.jar
  ```
  Se mancano, lancia `mvn clean install` dalla radice. Durante la build di `groucho-lsh-rest` la
  porta 8080 deve essere libera.
- [ ] Esiste il jar con i **test** di JPacman (il pom di jpacman-framework lo crea con `test-jar`):
  ```bash
  ls ~/tesi/jpacman-framework/target/jpacman-framework-8.1.1-tests.jar
  ```
  Se manca: `(cd ~/tesi/jpacman-framework && mvn clean install -DskipTests)`.
- [ ] Serve un display grafico (su WSL: WSLg). Prova con `xmessage ciao`: deve aprirsi una finestrella.

---

## 0b. Il primo profilo: `pacmanProfile` (verifica delle annotazioni, già nel repository)

Questo profilo **c'è già** in `groucho-lab/pom.xml`: non va incollato. Lo riporto per capire cosa
fa, perché `pacmanGameProfile` usa lo stesso meccanismo (stessi agent, stessa JRE) e va inserito
subito dopo di lui nel pom.

Cosa fa, pezzo per pezzo:

- **`maven-surefire-plugin` con `skipTests`**: salta i test unitari di groucho-lab, che qui non
  servono.
- **`maven-failsafe-plugin`, esecuzione `pacman`**: esegue solo `PacmanAnnotationTest_IT`, nella
  fase `integration-test` (dopo `package`, quando il jar di groucho-lab esiste già).
- **`<jvm>`**: il test gira sulla JRE di CROCHET (`groucho-crochet/target/jre-inst`).
- **`<argLine>`**: i tre agent, nello stesso ordine di `pacmanGameProfile`. Il file di
  configurazione è `testingConfPacman.properties`, che punta a `model.json`.

Il test controlla che:

- `Game.move(Player, Direction)` e `Level.move(Unit, Direction)` siano annotati;
- le annotazioni abbiano i valori di `model.json` (classe e metodo di test, carving depth 1,
  `pauseOtherThreads = false`);
- `Game.start()`, che non è nel JSON, **non** sia annotato.

- [ ] Controlla che il profilo sia nel pom:
  ```bash
  grep -n "<id>pacmanProfile</id>" groucho-lab/pom.xml
  ```
  Il blocco che devi trovare (solo da leggere):
  ```xml
  		<!-- JPacman: checks that groucho-lab annotates the methods listed in demopacman/model.json -->
  		<profile>
  			<id>pacmanProfile</id>
  			<activation>
  				<activeByDefault>false</activeByDefault>
  			</activation>
  			<build>
  				<plugins>
  					<plugin>
  						<groupId>org.apache.maven.plugins</groupId>
  						<artifactId>maven-surefire-plugin</artifactId>
  						<version>${maven-surefire.version}</version>
  						<configuration>
  							<skipTests>true</skipTests>
  						</configuration>
  					</plugin>
  					<plugin>
  						<groupId>org.apache.maven.plugins</groupId>
  						<artifactId>maven-failsafe-plugin</artifactId>
  						<version>2.19.1</version>
  						<executions>
  							<execution>
  								<id>pacman</id>
  								<goals>
  									<goal>integration-test</goal>
  									<goal>verify</goal>
  								</goals>
  								<configuration>
  									<test>it.cnr.iasi.saks.groucho.demoPacman.PacmanAnnotationTest_IT</test>
  									<reuseForks>false</reuseForks>
  									<useUnlimitedThreads>true</useUnlimitedThreads>
  									<jvm>${groucho-crochet.build.directory}/jre-inst/bin/java</jvm>
  									<argLine>
  										-Xmx4G
  										-agentpath:${groucho-crochet.build.directory}/libtagging.so
  										-javaagent:${groucho-crochet.build.directory}/${groucho-crochet.build.finalName}.jar
  										-Xbootclasspath/p:${groucho-crochet.build.directory}/${groucho-crochet.build.finalName}.jar
  										@{argLine}
  										-javaagent:${groucho-lab.build.directory}/${groucho-lab.build.finalName}.jar
  										-Xbootclasspath/p:${groucho-lab.build.depencenciesDirectory}
  										-javaagent:${groucho-core.build.directory}/${groucho-core.build.finalName}.jar
  										-Xbootclasspath/p:${groucho-core.build.directory}/${groucho-core.build.finalName}.jar:${groucho-core.build.directory}/asm-all-5.0.3.jar
  										-Dgroucho.config.file.location=${groucho-lab.build.directory}/../src/test/resources/demoPacman/testingConfPacman.properties
  									</argLine>
  								</configuration>
  							</execution>
  						</executions>
  					</plugin>
  				</plugins>
  			</build>
  		</profile>
  ```
  Se non c'è, completa prima `TUTORIAL_PACMAN.md` (passo 2c).
- [ ] I file che usa, già nel repository (solo da leggere):
  `groucho-lab/src/test/resources/demoPacman/model.json`
  ```json
  {
    "lst" : [ {
      "className" : "nl.tudelft.jpacman.game.Game",
      "methodName" : "move",
      "annotation" : {
        "invivoTestClass" : "it.cnr.iasi.saks.groucho.demoPacman.PacmanInvivoTestClass",
        "invivoTest" : "invivoTestMethod",
        "carvingDepth" : 1,
        "pauseOtherThreads" : false
      }
    }, {
      "className" : "nl.tudelft.jpacman.level.Level",
      "methodName" : "move",
      "annotation" : {
        "invivoTestClass" : "it.cnr.iasi.saks.groucho.demoPacman.PacmanInvivoTestClass",
        "invivoTest" : "invivoTestMethod",
        "carvingDepth" : 1,
        "pauseOtherThreads" : false
      }
    } ]
  }
  ```
  `groucho-lab/src/test/resources/demoPacman/testingConfPacman.properties`
  ```properties
  # Configuration of the demoPacman tests (profile pacmanProfile of groucho-lab)

  # JSON with the methods to annotate: it is read from the CLASSPATH (target/test-classes), not from the filesystem
  groucho.lab.intrument.jsonFile=demoPacman/model.json

  # Same governance manager as the os-cache experiments: the in-vivo test is activated with a configurable probability
  groucho.governance.manager.class=it.cnr.iasi.saks.groucho.performanceOverheadTest.TestGovernanceManager_ActivationWithProbability

  # Packages that the agents must not transform: the same as testingConfExperiments.properties, plus Guava (com/google)
  groucho.transformer.disable.classesList=org/objectweb/asm,com/fasterxml/jackson,org/apache/log4j,javax,org/mockito,com/sun,org/apache/commons/logging,org/jacoco,com/google
  ```
- [ ] Eseguilo **prima** di costruire il secondo profilo, così sai che la base funziona. Il comando
  compila anche le classi di `demoPacman` in `groucho-lab/target/test-classes`:
  ```bash
  mvn -PpacmanProfile verify -pl groucho-lab > groucho-lab/target/pacman-annotations.log 2>&1
  grep -E "Tests run:.*PacmanAnnotationTest_IT|BUILD" groucho-lab/target/pacman-annotations.log
  ```
  Atteso:
  ```
  Tests run: 3, Failures: 0, Errors: 0, Skipped: 0, Time elapsed: ... - in it.cnr.iasi.saks.groucho.demoPacman.PacmanAnnotationTest_IT
  [INFO] BUILD SUCCESS
  ```
  Nel log compare anche `Tests run: 3 ... SimpleTest_IT`: è l'esecuzione failsafe già definita nel
  pom per tutti i build, ed è normale.

---

## 1. Quali test originali si eseguono

I test sono eseguiti **così come sono**: JUnit crea l'istanza della classe di test, chiama il
`@BeforeEach`, il test, l'`@AfterEach`, e genera i casi dei `@ParameterizedTest`. Ogni test lavora
sulla sua fixture (mock, `BasicSquare`, mappe costruite con `MapParser`) e non vede la partita.

| Classe originale (jar `tests`) | Test per sessione | Note |
|---|---|---|
| `board.BoardFactoryTest` | 5 | |
| `board.BoardTest` | 5 (2 + 3 righe del `@CsvSource`) | |
| `board.OccupantTest` | 3 | |
| `board.SquareTest` | 3 | |
| `level.LevelTest` | 7 su 8 | **escluso `start`**: avvia un `Level` con un fantasma mock e non lo ferma mai (vedi sotto) |
| `npc.ghost.NavigationTest` | 8 | `testFullSizedLevel` legge `/board.txt` dal jar del gioco |
| `sprite.SpriteTest` | 8 | |
| **Totale** | **39** | |

Non si eseguono:

- `LauncherSmokeTest`, `integration.StartupSystemTest`, `e2e.framework.startup.StartupTest`
  (Cucumber): creano un nuovo `Launcher`, cioè una seconda finestra e altri thread dei fantasmi,
  mentre la partita vera è ferma nella sessione.
- `LevelTest.start`: con `mvn test` è innocuo perché la JVM termina subito dopo. Qui lascia acceso
  l'executor del fantasma mock, **un thread in più a ogni sessione**. Dopo qualche decina di sessioni
  GROUCHO non riesce più a mettere in pausa tutti i thread all'inizio di una sessione e la partita si
  blocca (nel log: `Waiting: 49, InvivoReq: 1, Threads: 51` ripetuto all'infinito).
- Il pacchetto `nl.tudelft.jpacman.invivo` (`InVivoLiveGameSuite`, `InvivoDummy`,
  `InvivoGhostsDummy`): è nel jar `tests` ma non contiene test originali.

---

## 2. Installare il jar dei test di JPacman in `resources`

Il jar dei test va nel repository Maven del modulo (`data-local`, cioè
`groucho-lab/src/test/resources/libs`), accanto al jar principale, con **classifier** `tests`.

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
  - `-Dclassifier=tests`: stesso artefatto del jar principale, ma "variante test". Nel pom lo
    richiamerai con `<classifier>tests</classifier>`.
  - `-DgeneratePom=false`: il pom di `jpacman-framework 8.1.1` c'è già.
  - `-DcreateChecksum=true`: crea `.md5` e `.sha1`, che Maven controlla quando legge `data-local`.
- [ ] Controlla:
  ```bash
  find groucho-lab/src/test/resources/libs/nl -name '*tests*'
  ```
  Output atteso: il `.jar`, il `.jar.md5` e il `.jar.sha1`. Risultano modificati anche
  `maven-metadata-local.xml` e i suoi checksum: è normale.

---

## 3. Probabilità di attivazione: il valore nel Governance Manager

Il Governance Manager è `TestGovernanceManager_ActivationWithProbability` di groucho-core, **senza
modifiche**. A ogni mossa intercettata decide se aprire la sessione confrontando un numero casuale
con il campo statico `probability`:

```java
// groucho-core/src/test/java/it/cnr/iasi/saks/groucho/performanceOverheadTest/TestGovernanceManager_ActivationWithProbability.java
private static float probability = 0.5f;
```

Con il comando del framework (`nl.tudelft.jpacman.Launcher`) nessuno chiama
`setActivationProbability(...)`, quindi vale **0.5**: in media una mossa su due apre una sessione.

- [ ] Per usare un'altra probabilità (per esempio 1, una sessione a ogni mossa), cambia il valore
  in quella riga e reinstalla groucho-core, perché groucho-lab usa il suo jar `tests` da `~/.m2`:
  ```bash
  mvn -q install -pl groucho-core -DskipTests
  ```
  Gli esperimenti OSCache, JCS e fastjson chiamano sempre `setActivationProbability(...)` prima di
  usarlo, quindi il valore iniziale non li cambia.

---

## 4. (Non serve più) Il runner `JPacmanOriginalSuite`

Una versione precedente di questo tutorial eseguiva i test sugli oggetti vivi: un runner
(`JPacmanOriginalSuite`) saltava il `@BeforeEach`, scriveva l'oggetto vivo nel campo del test e
faceva checkpoint/rollback attorno a ogni test. Eseguendo i test così come sono, tutto questo lo fa
JUnit, e il runner non serve.

- [ ] Se l'avevi già creato, cancellalo:
  ```bash
  rm -f groucho-lab/src/test/java/it/cnr/iasi/saks/groucho/demoPacman/JPacmanOriginalSuite.java
  ```

---

## 5. La classe in-vivo: `PacmanOriginalSuiteInvivoTestClass`

GROUCHO chiama `invivoTestMethod(Context)` quando la sessione si attiva su
`Level.move(Unit, Direction)`. La classe avvia il motore di JUnit 5 sui test del passo 1, con la
stessa API che usa surefire (`junit-platform-launcher`), e stampa il riepilogo. Dal `Context` usa
solo il `Level`, per il lock, e il nome dell'unità che si muove, per il log.

**Dove sta: `groucho-lab/src/pacmanGame/java`, non `src/test/java`.** La classe importa JUnit 5, e
le dipendenze di JUnit 5 stanno solo nel profilo `pacmanGameProfile` (passo 7). Se fossero nella
build di default, surefire 3.0.0-M4 troverebbe `junit-platform-engine` sul classpath, passerebbe al
provider JUnit Platform e smetterebbe di eseguire i test JUnit 4 di groucho-lab. Il profilo aggiunge
quindi anche questa cartella ai sorgenti di test (`build-helper-maven-plugin`): con il profilo la
classe si compila con JUnit 5 sul classpath, senza il profilo la build di default non la vede
proprio.

I passaggi di `runOriginalTests`, numerati anche nei commenti:

1. **Selettori**: dove sono i test. `selectClass("...BoardTest")` per una classe intera,
   `selectMethod("...LevelTest#noStart")` per un solo metodo: è così che si lascia fuori
   `LevelTest.start`.
2. **Builder → request**: cosa eseguire, impacchettato in un oggetto immutabile.
3. **Listener** (`SummaryGeneratingListener`): chi registra l'esito di ogni test.
4. **Launcher** (`LauncherFactory.create()`): chi esegue; trova sul classpath il motore
   `junit-jupiter-engine`.
5. **`execute`**: discovery ed esecuzione, sincrone, sul thread della mossa.
6. **Summary**: i conteggi e, se qualcosa fallisce, gli stack trace (`printFailuresTo`).

Due scelte attorno ai test:

- **Lock delle mosse (`moveLock` privato di `Level`) e controllo `isInProgress()`.** Non servono ai
  test, che non toccano la partita, ma al rollback di fine sessione di groucho-core, che riporta
  indietro il `Level` e tutto ciò che si raggiunge da lì, executor e thread dei fantasmi compresi.
  Se la partita finisse durante la sessione, il rollback "resusciterebbe" thread già terminati e il
  `Game.stop()` successivo farebbe crashare la JVM (passo 9). `moveLock` è privato, quindi si
  legge con la riflessione: è l'unica rimasta nella classe.
- **Il thread di Swing non va fermato.** I test non mettono niente sulla tavola viva, quindi la
  finestra può ridisegnarsi. Niente `SwingUtilities.invokeAndWait` (era il deadlock del passo 9).

- [ ] Crea la cartella e la classe
  `groucho-lab/src/pacmanGame/java/it/cnr/iasi/saks/groucho/demoPacman/PacmanOriginalSuiteInvivoTestClass.java`.
  Se l'avevi già creata in `src/test/java`, spostala (la build di default non la compilerebbe più):
  ```bash
  mkdir -p groucho-lab/src/pacmanGame/java/it/cnr/iasi/saks/groucho/demoPacman
  git mv groucho-lab/src/test/java/it/cnr/iasi/saks/groucho/demoPacman/PacmanOriginalSuiteInvivoTestClass.java \
    groucho-lab/src/pacmanGame/java/it/cnr/iasi/saks/groucho/demoPacman/   # solo se esiste già
  ```
  Contenuto:
  ```java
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

  import java.io.PrintWriter;
  import java.lang.reflect.Field;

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

      public boolean invivoTestMethod(final Context c) throws Exception {
          final Level level = (Level) c.getInstrumentedObject();

          // the ghosts move on their own threads and Pac-Man on the Swing thread: holding the lock of
          // Level.move keeps the level still (and the game cannot end) until the tests are over
          synchronized (moveLock(level)) {
              if (!level.isInProgress()) {
                  return true;
              }
              System.out.println("[demoPacman] original tests during the move of "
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
              summary.printFailuresTo(new PrintWriter(System.out, true));
          }
          synchronized (PacmanOriginalSuiteInvivoTestClass.class) {
              passed += succeeded;
              failed += notPassed;
              System.out.println("[demoPacman] original tests: found=" + summary.getTestsFoundCount()
                      + " passed=" + succeeded + " failed=" + notPassed
                      + " (so far: passed=" + passed + " failed=" + failed + ")");
          }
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
  ```

---

## 6. JSON dei metodi da annotare e configurazione di GROUCHO

Il JSON e il `.properties` sono separati da quelli della demo esistente (`model.json`,
`testingConfPacman.properties`), così `pacmanProfile` continua a
funzionare come prima.

- [ ] Crea `groucho-lab/src/test/resources/demoPacman/model-original-suite.json`. Basta
  `Level.move`, perché da lì passano tutte le mosse, di Pac-Man e dei fantasmi.
  - `invivoTestClass` / `invivoTest`: la classe e il metodo del passo 5;
  - `carvingDepth`: profondità della cattura del contesto. Con 1 arrivano gli argomenti di
    `move`: l'unità (`get(0)`) e la direzione (`get(1)`);
  - `pauseOtherThreads`: **groucho-core oggi lo ignora** (`CrochetMethodVisitor` crea sempre il
    `Context` con `true`). Lo lasciamo per completezza.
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
  - `groucho.lab.intrument.jsonFile`: il JSON qui sopra, letto **dal classpath** (Maven lo copia in
    `target/test-classes`); il refuso `intrument` è il nome vero della chiave;
  - `groucho.governance.manager.class`: il manager del passo 3 (la probabilità è nel manager, non qui);
  - `groucho.transformer.disable.classesList`: pacchetti che gli agent non devono trasformare; oltre
    a quelli della demo ci sono le librerie usate solo dai test originali.
  ```properties
  # Configuration of the game with the original JPacman tests (profile pacmanGameProfile of groucho-lab)

  # JSON with the methods to annotate: it is read from the CLASSPATH (target/test-classes), not from the filesystem
  groucho.lab.intrument.jsonFile=demoPacman/model-original-suite.json

  # The in-vivo session is activated with probability p: same Governance Manager as the OSCache experiments.
  # p is the value of the field "probability" of the class (0.5): to change it, edit that value in groucho-core
  # and reinstall groucho-core (mvn -q install -pl groucho-core -DskipTests)
  groucho.governance.manager.class=it.cnr.iasi.saks.groucho.performanceOverheadTest.TestGovernanceManager_ActivationWithProbability

  # Packages that the agents must not transform: the ones of testingConfPacman.properties, plus the libraries
  # used only by the original JPacman tests (Mockito's ByteBuddy and Objenesis, AssertJ, JUnit 5, opentest4j).
  # The mock classes that Mockito generates at run time (e.g. nl/tudelft/jpacman/board/Unit$MockitoMock$...)
  # cannot be excluded without excluding JPacman itself: groucho-core logs "java.io.IOException: Class not found"
  # for each of them and goes on.
  groucho.transformer.disable.classesList=org/objectweb/asm,com/fasterxml/jackson,org/apache/log4j,javax,org/mockito,com/sun,org/apache/commons/logging,org/jacoco,com/google,net/bytebuddy,org/objenesis,org/assertj,org/junit,org/opentest4j,org/apiguardian
  ```

---

## 7. Il profilo `pacmanGameProfile` (`groucho-lab/pom.xml`)

Il profilo fa quattro cose:

1. **Aggiunge le dipendenze dei test originali** (jar `tests` di JPacman, motore JUnit 5
   `junit-jupiter-engine` e `junit-jupiter-params`, `junit-platform-launcher`, AssertJ) **solo
   quando è attivo**. Le versioni sono quelle del pom di jpacman-framework. Mockito e Guava ci sono
   già in groucho-lab, con versioni diverse da jpacman (Mockito 3.3.3 invece di 2.18.0, Guava 18.0
   invece di 24.1-jre), ma le API usate dai test (`mock`, `when`, `verify`, `Lists.newArrayList`)
   sono le stesse.
2. **Aggiunge la cartella `src/pacmanGame/java` ai sorgenti di test** con `build-helper-maven-plugin`
   (goal `add-test-source`, fase `generate-test-sources`): lì c'è la classe che importa JUnit 5
   (passo 5).
3. **Salta i test** di groucho-lab (`skipTests`): il profilo serve solo a giocare.
4. **Avvia la partita** con `exec-maven-plugin` sulla JRE di CROCHET, nella fase `integration-test`.
   È dopo `package`, quindi il jar di groucho-lab (che è uno degli agent) esiste già. Gli argomenti
   della JVM, in ordine:
   - `-agentpath:...libtagging.so`, `-javaagent:` e `-Xbootclasspath/p:` del jar CROCHET:
     checkpoint e rollback;
   - `-javaagent:` del jar di groucho-lab: legge il JSON e aggiunge `@TestableInVivo` a `Level.move`;
   - `-javaagent:` e `-Xbootclasspath/p:` di groucho-core: vede l'annotazione e inietta la chiamata
     alla sessione;
   - `-Dgroucho.config.file.location=`: il `.properties` del passo 6;
   - `-classpath <classpath/>`: tutto il classpath di test calcolato da Maven, profilo compreso.
     Deve contenere le classi di groucho-lab, perché groucho-core carica manager e classe in-vivo
     con il class loader di sistema;
   - la classe principale: `nl.tudelft.jpacman.Launcher`.

Le proprietà che si possono cambiare con `-D...` su `mvn`:

| Proprietà | Default | A cosa serve |
|---|---|---|
| `pacman.game.mainClass` | `nl.tudelft.jpacman.Launcher` | un'altra classe di avvio |
| `pacman.game.config` | `.../demoPacman/testingConfPacmanOriginalSuite.properties` | un'altra configurazione di GROUCHO |

- [ ] In `groucho-lab/pom.xml`, dentro `<profiles>`, cerca la fine di `pacmanProfile`. È il
  `</profile>` che precede `<!--  -->` e `<profile><id>jacocoCoverageExperimentProfile</id>`:
  ```bash
  grep -n "<id>pacmanProfile</id>\|<id>jacocoCoverageExperimentProfile</id>" groucho-lab/pom.xml
  ```
  Subito dopo quel `</profile>`, incolla:
  ```xml
  		<!-- JPacman game with in-vivo sessions that run the ORIGINAL tests of jpacman-framework
  		     (jar with classifier "tests") as they are, during the live game. It starts the main class of the framework,
  		     nl.tudelft.jpacman.Launcher, opens the game window and waits until it is closed.
  		     Run it from the repository root:
  		       mvn -PpacmanGameProfile verify -pl groucho-lab
  		     The in-vivo session is activated on a move of the running game with the probability p of
  		     TestGovernanceManager_ActivationWithProbability (groucho-core, field "probability", 0.5):
  		     to change it, edit that value and reinstall groucho-core (mvn -q install -pl groucho-core -DskipTests) -->
  		<profile>
  			<id>pacmanGameProfile</id>
  			<activation>
  				<activeByDefault>false</activeByDefault>
  			</activation>
  			<properties>
  				<!-- no unit or integration tests: this profile only plays the game -->
  				<skipTests>true</skipTests>
  				<pacman.game.mainClass>nl.tudelft.jpacman.Launcher</pacman.game.mainClass>
  				<pacman.game.config>${basedir}/src/test/resources/demoPacman/testingConfPacmanOriginalSuite.properties</pacman.game.config>
  			</properties>
  			<!-- needed only to run the original tests: outside this profile the default build does not see them
  			     (with JUnit 5 on its classpath, surefire would stop running the JUnit 4 tests of groucho-lab) -->
  			<dependencies>
  				<dependency>
  					<groupId>nl.tudelft.jpacman</groupId>
  					<artifactId>jpacman-framework</artifactId>
  					<version>8.1.1</version>
  					<classifier>tests</classifier>
  					<scope>test</scope>
  				</dependency>
  				<!-- the JUnit 5 engine that runs the original tests (it brings junit-jupiter-api) -->
  				<dependency>
  					<groupId>org.junit.jupiter</groupId>
  					<artifactId>junit-jupiter-engine</artifactId>
  					<version>5.1.1</version>
  					<scope>test</scope>
  				</dependency>
  				<!-- the API to start the engine from the in-vivo test class (the one surefire uses) -->
  				<dependency>
  					<groupId>org.junit.platform</groupId>
  					<artifactId>junit-platform-launcher</artifactId>
  					<version>1.1.1</version>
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
  					<!-- the classes of the game (src/pacmanGame/java) import JUnit 5: they are test sources
  					     of this profile only, the default build does not compile them -->
  					<plugin>
  						<groupId>org.codehaus.mojo</groupId>
  						<artifactId>build-helper-maven-plugin</artifactId>
  						<version>3.6.0</version>
  						<executions>
  							<execution>
  								<id>add-pacman-game-sources</id>
  								<phase>generate-test-sources</phase>
  								<goals>
  									<goal>add-test-source</goal>
  								</goals>
  								<configuration>
  									<sources>
  										<source>${basedir}/src/pacmanGame/java</source>
  									</sources>
  								</configuration>
  							</execution>
  						</executions>
  					</plugin>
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
> di test, surefire potrebbe passare al provider JUnit Platform ed eseguire zero test JUnit 4 di
> groucho-lab, senza segnalarlo. Tenendole nel profilo, la build di default resta identica.

---

## 8. Verifiche

Alla fine devono funzionare **entrambi** i profili. Il secondo non deve aver rotto il primo.

### 8a. La build di default non è cambiata

- [ ] Senza profilo, i sorgenti di test compilano e le classi di `src/pacmanGame/java` restano fuori:
  ```bash
  mvn -q -o clean test-compile -pl groucho-lab && echo OK
  ls groucho-lab/target/test-classes/it/cnr/iasi/saks/groucho/demoPacman/
  ```
  Atteso `OK`, e nell'elenco **non** deve comparire `PacmanOriginalSuiteInvivoTestClass.class`.

### 8a-bis. Il primo profilo funziona ancora (`pacmanProfile`)

- [ ] Rilancia la verifica delle annotazioni del passo 0b:
  ```bash
  mvn -PpacmanProfile verify -pl groucho-lab > groucho-lab/target/pacman-annotations.log 2>&1
  grep -E "Tests run:.*PacmanAnnotationTest_IT|BUILD" groucho-lab/target/pacman-annotations.log
  ```
  Atteso di nuovo `Tests run: 3, Failures: 0, ...` e `BUILD SUCCESS`. I due profili usano JSON e
  `.properties` diversi, quindi `pacmanGameProfile` non cambia cosa viene annotato qui.
- [ ] Controlla che nel pom ci siano tutti e due, uno dopo l'altro:
  ```bash
  grep -n "<id>pacmanProfile</id>\|<id>pacmanGameProfile</id>" groucho-lab/pom.xml
  ```
  Devono comparire due righe, prima `pacmanProfile` e poi `pacmanGameProfile`.

### 8b. Partita con il secondo profilo (`pacmanGameProfile`)

- [ ] Lancia il profilo, salvando anche il log:
  ```bash
  mvn -PpacmanGameProfile verify -pl groucho-lab 2>&1 | tee groucho-lab/target/pacman-game.log
  ```
- [ ] Premi **Start** e gioca con le frecce. Quando una mossa apre una sessione (in media una su
  due, con p = 0.5) il gioco si ferma un istante: i test girano tenendo il lock delle mosse. Nel
  terminale scorrono `[demoPacman] original tests during the move of ...` e
  `[demoPacman] original tests: found=39 passed=39 failed=0 ...`.
- [ ] Chiudi la finestra: Maven termina con `BUILD SUCCESS`.
- [ ] Controlla il log:
  ```bash
  grep -c 'original tests during the move' groucho-lab/target/pacman-game.log
  grep -c 'original tests: found=39 passed=39 failed=0' groucho-lab/target/pacman-game.log
  grep -cE 'SIGSEGV|failed=[1-9]' groucho-lab/target/pacman-game.log
  grep -oE 'Threads: [0-9]+' groucho-lab/target/pacman-game.log | awk '{print $2}' | sort -n | tail -1
  ```
  Atteso: i primi due numeri uguali (ogni sessione esegue tutti i 39 test e passano), il terzo `0`,
  l'ultimo piccolo (4 nelle prove). Se il numero di thread cresce di uno a ogni sessione, in
  `ORIGINAL_TESTS` c'è di nuovo `LevelTest` intero (passo 1).
- [ ] Controlla quali unità hanno aperto le sessioni:
  ```bash
  grep -oE 'original tests during the move of [A-Za-z]+' groucho-lab/target/pacman-game.log | awk '{print $NF}' | sort | uniq -c
  ```
  Compaiono `Player` e i fantasmi (`Blinky`, `Pinky`, `Inky`, `Clyde`); le proporzioni cambiano
  molto da una partita all'altra.

### 8c. Lo stesso, con il comando del framework

Il profilo lancia lo stesso `nl.tudelft.jpacman.Launcher` del comando suggerito da jpacman-framework
(`java -classpath target/jpacman-framework-<VERSION>.jar nl.tudelft.jpacman.Launcher`). Per avere
le sessioni in-vivo, a quel comando vanno aggiunti la JRE di CROCHET, gli agent, la configurazione
e un classpath più ampio. Dopo aver eseguito almeno una volta il passo 8b (che popola
`groucho-lab/target/dependency`), dalla radice:

```bash
C=groucho-crochet/target; G=groucho-core/target; L=groucho-lab/target
$C/jre-inst/bin/java -Xmx4G \
  -agentpath:$C/libtagging.so \
  -javaagent:$C/CRIJ-0.0.1-SNAPSHOT.jar -Xbootclasspath/p:$C/CRIJ-0.0.1-SNAPSHOT.jar \
  -javaagent:$L/groucho-lab-1.0-SNAPSHOT.jar \
  -javaagent:$G/groucho-core-1.0-SNAPSHOT.jar \
  -Xbootclasspath/p:$G/groucho-core-1.0-SNAPSHOT.jar:$G/asm-all-5.0.3.jar \
  -Dgroucho.config.file.location=groucho-lab/src/test/resources/demoPacman/testingConfPacmanOriginalSuite.properties \
  -classpath "$L/dependency/jpacman-framework-8.1.1.jar:$L/test-classes:$L/classes:$L/dependency/*" \
  nl.tudelft.jpacman.Launcher
```

Le ultime due righe sono il comando del framework, con il classpath allargato.

---

## 9. Problemi incontrati (e perché il codice è fatto così)

| Sintomo | Causa | Soluzione adottata |
|---|---|---|
| `NullPointerException` in `BoardPanel.render` sul thread `AWT-EventQueue` | (versione con lo stato vivo iniettato) la finestra si ridisegnava mentre sulla tavola viva c'erano i mock dei test | Non succede più: i test così come sono non toccano la tavola viva |
| `NullPointerException` in `Level.move` dopo la prima sessione | (versione con lo stato vivo iniettato) `OccupantTest` spostava l'unità viva e il rollback del solo `Level` non la ripristinava | Non succede più, per lo stesso motivo |
| **La partita si blocca dopo qualche decina di sessioni**, nel log `Waiting: N, InvivoReq: 1, Threads: N+2` all'infinito | `LevelTest.start` avvia un `Level` con un fantasma mock e non lo ferma: un executor in più a ogni sessione, finché GROUCHO non riesce più a mettere in pausa tutti i thread | `LevelTest` elencato metodo per metodo, senza `start` (passo 1) |
| **La partita si blocca alla prima sessione** e non torna più | Deadlock: la sessione su un thread fantasma aspettava il thread di Swing con `invokeAndWait`, ma GROUCHO aveva messo in pausa quel thread (`AbstractGovernanceManager.pauseMe`) perché, a una pressione di tasto, aveva creato un oggetto (`AtkKeyEvent`) durante l'attivazione della sessione. L'avrebbe ripreso solo a fine sessione | Niente `invokeAndWait`: i test girano direttamente sul thread della mossa, senza passare dal thread di Swing (passo 5) |
| **`SIGSEGV` della JVM** (`hs_err_pid*.log`, crash in `Thread.isInterrupted` dentro `Game.stop()`) | La partita finiva durante una sessione e `Game.stop()` chiudeva i thread dei fantasmi. Poi il rollback (che arriva a tutto ciò che si raggiunge dal `Level`, executor e `Thread` compresi) li rimetteva "vivi", e il `Game.stop()` successivo toccava un thread già terminato | Lock delle mosse preso **prima** di tutto il resto, e test saltati se `!level.isInProgress()` |
| `java.io.IOException: Class not found` su `...Unit$MockitoMock$...` | groucho-core prova a leggere il bytecode delle classi dei mock, generate in memoria da Mockito | Nessuna: è innocuo |
| `InterruptedException` stampata da `AbstractGovernanceManager.waitOtherThreadsPaused` a fine partita | `Game.stop()` interrompe il thread di un fantasma che stava aspettando l'attivazione di una sessione | Nessuna: è innocua; la sessione vede la partita finita e non esegue i test |
| Righe `Invoked Instrumentation for Constructors` / `Notify that in case it will pause ...` | groucho-core le stampa a ogni costruttore delle classi strumentate, anche negli esperimenti OSCache | Nessuna: è solo rumore |

---

## 10. Limiti di questa versione

- I test girano sulla loro fixture, non sullo stato catturato: passano o falliscono come con
  `mvn test`, qualunque sia lo stato della partita. Per verificare lo stato vivo servirebbe una
  versione che scrive gli oggetti vivi nei campi dei test, o una "configurabile" che riscrive gli
  oracoli, come `ConfigurableLRUCacheUnitTest` per OSCache.
- Il motore di JUnit si avvia a ogni sessione: ogni mossa che apre una sessione costa l'esecuzione
  di 39 test, e il gioco rallenta visibilmente (con p = 1, a ogni mossa).
- In una prova automatica su cinque la JVM è uscita (codice 0, `BUILD SUCCESS`) a metà di una
  sessione, senza i messaggi di fine partita. Nelle altre quattro no; la causa non è stata trovata.
- Per cambiare p bisogna modificare il codice del Governance Manager e reinstallare groucho-core
  (passo 3). Per attivare la sessione solo sugli
  stati nuovi servono i Governance Manager basati sulla storia (LSH) del branch `feature/history-gm`.
- Resta un intervallo di pochi microsecondi in cui la partita può ancora finire durante la sessione:
  tra il checkpoint di GROUCHO e l'acquisizione del lock, e tra il rilascio del lock e il rollback.
  Chiuderlo richiederebbe una modifica a groucho-core.
- Il flag `pauseOtherThreads` del JSON non ha effetto finché `CrochetMethodVisitor` non lo passa al
  `Context`.

---

## 11. Commit

- [ ] Controlla i file:
  ```bash
  git status --short
  ```
  Devono comparire:
  ```
   M groucho-lab/pom.xml
   M groucho-lab/src/test/resources/libs/nl/tudelft/jpacman/jpacman-framework/maven-metadata-local.xml
   M groucho-lab/src/test/resources/libs/nl/tudelft/jpacman/jpacman-framework/maven-metadata-local.xml.md5
   M groucho-lab/src/test/resources/libs/nl/tudelft/jpacman/jpacman-framework/maven-metadata-local.xml.sha1
  ?? groucho-lab/src/pacmanGame/
  ?? groucho-lab/src/test/resources/demoPacman/model-original-suite.json
  ?? groucho-lab/src/test/resources/demoPacman/testingConfPacmanOriginalSuite.properties
  ?? groucho-lab/src/test/resources/libs/nl/tudelft/jpacman/jpacman-framework/8.1.1/jpacman-framework-8.1.1-tests.jar
  ?? groucho-lab/src/test/resources/libs/nl/tudelft/jpacman/jpacman-framework/8.1.1/jpacman-framework-8.1.1-tests.jar.md5
  ?? groucho-lab/src/test/resources/libs/nl/tudelft/jpacman/jpacman-framework/8.1.1/jpacman-framework-8.1.1-tests.jar.sha1
  ```
- [ ] Aggiungi e committa:
  ```bash
  git add groucho-lab/pom.xml \
    groucho-lab/src/pacmanGame \
    groucho-lab/src/test/resources/demoPacman \
    groucho-lab/src/test/resources/libs/nl
  git commit -m "Play JPacman with in-vivo sessions that run the original JPacman tests (pacmanGameProfile)"
  ```

---

## Problemi frequenti

| Sintomo | Causa e soluzione |
|---|---|
| `Could not resolve dependencies ... jpacman-framework:jar:tests:8.1.1` | Il jar dei test non è in `data-local`: ripeti il passo 2. Se lo reinstalli, cancella anche `~/.m2/repository/nl/tudelft/jpacman`. |
| `ClassNotFoundException: it.cnr.iasi.saks.groucho.demoPacman.PacmanOriginalSuiteInvivoTestClass` stampata a ogni sessione | La partita è partita senza il profilo (per esempio con il comando del passo 8c prima di aver eseguito il 9b), quindi la classe non è stata compilata. groucho-core cattura l'errore e la sessione non esegue nulla. Esegui prima `mvn -PpacmanGameProfile verify -pl groucho-lab`. |
| `package org.junit.platform... does not exist` in fase di compilazione | Il profilo non ha `junit-platform-launcher` o `junit-jupiter-engine` (passo 7), oppure le classi sono finite in `src/test/java` invece che in `src/pacmanGame/java`. |
| La finestra non compare, o nella barra di Windows il titolo è `[WARN:COPY MODE] JPac-Man` con l'anteprima vuota | Problema di WSLg, non della JVM: chiudi tutto, `wsl --shutdown` da PowerShell, riapri WSL. Se resta, `wsl --update`. |
| Il gioco si blocca alla prima sessione | Stai usando la vecchia `PacmanOriginalSuiteInvivoTestClass` con `invokeAndWait`: usa quella del passo 5. |
| `SIGSEGV` e un `hs_err_pid*.log` in `groucho-lab/` | Vecchia versione senza lock preso prima e senza controllo `isInProgress()`: usa quella del passo 5. |
| `Cannot run program ".../jre-inst/bin/java"` | Manca la JRE di CROCHET: `mvn clean install` dalla radice. |
