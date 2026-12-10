# Tutorial: integrare JPacman in groucho-lab

Obiettivo: aggiungere JPacman come libreria di `groucho-lab`, configurare un profilo Maven dedicato,
indicare in un JSON i metodi di JPacman da annotare con `@TestableInVivo` e verificare con un test
che l'agent di groucho-lab li annoti davvero.

Lo schema è lo stesso usato per os-cache:

| Elemento | os-cache | JPacman (questo tutorial) |
|---|---|---|
| Libreria | dipendenza Maven (`opensymphony:oscache`) | jar nel repository locale `src/test/resources/libs` (come `com.local:jvmserializers`) |
| Profilo | `osCacheExperimentsProfile` | `pacmanProfile` |
| Configurazione | `testingConfExperiments.properties` | `demopacman/testingConfPacman.properties` |
| Metodi da annotare | `modelResourceExperiments.json` | `demopacman/model.json` |
| Classe in-vivo | `OSCachePrinterInvivoTestClass` | `PacmanInvivoTestClass` |
| Test sulle annotazioni | `SimpleOSCacheTest_IT` | `PacmanAnnotationTest_IT` |

Tutti i percorsi sono relativi alla radice del repository (`~/tesi/groucho`), salvo dove indicato.
Spunta ogni casella man mano che completi il passo.

---

## 0. Prerequisiti

- [ ] Sei sul branch `feature/pacman` e il working tree è pulito:
  ```bash
  cd ~/tesi/groucho
  git switch feature/pacman
  git status            # nessun file modificato (documentation/ può comparire come non tracciato)
  ```
- [ ] La shell usa il JDK 8 (CROCHET non compila con Java 11+):
  ```bash
  export JAVA_HOME=/usr/lib/jvm/java-8-openjdk-amd64
  export PATH=$JAVA_HOME/bin:$PATH
  export MAVEN_OPTS="-Xms1024m -Xmx2g"
  java -version         # deve mostrare 1.8
  ```
- [ ] Il jar di JPacman è compilato. Deve esistere
  `~/tesi/jpacman-framework/target/original-jpacman-framework-8.1.1.jar`; se manca:
  ```bash
  (cd ~/tesi/jpacman-framework && mvn clean install -DskipTests)
  ```
- [ ] La build completa di groucho è già stata eseguita almeno una volta. Il profilo usa i jar degli
  altri moduli (`groucho-crochet/target`, `groucho-core/target`):
  ```bash
  mvn clean install
  ```

> **Perché `original-jpacman-framework-8.1.1.jar` e non `jpacman-framework-8.1.1.jar`?**
> Il secondo è un "fat jar" creato dal maven-shade-plugin: contiene anche Guava 24.1 (circa 2000
> classi `com/google/...`). groucho-lab dipende già da Guava 18, e due versioni di Guava sul classpath
> creerebbero conflitti negli altri test. Il jar `original-` contiene solo le 50 classi
> `nl/tudelft/jpacman`, che bastano per annotare e verificare i metodi.

---

## 1. Aggiungere la libreria di JPacman in `resources`

JPacman non è su Maven Central. Come `jvmserializers`, va installato nel repository Maven locale
del modulo, `groucho-lab/src/test/resources/libs`, che il pom dichiara con id `data-local`. Il jar
viene così versionato con il progetto e la build funziona anche in CI.

- [ ] Installa il jar nel repository locale di groucho-lab:
  ```bash
  mvn install:install-file \
    -Dfile=$HOME/tesi/jpacman-framework/target/original-jpacman-framework-8.1.1.jar \
    -DgroupId=nl.tudelft.jpacman \
    -DartifactId=jpacman-framework \
    -Dversion=8.1.1 \
    -Dpackaging=jar \
    -DlocalRepositoryPath=groucho-lab/src/test/resources/libs \
    -DcreateChecksum=true
  ```
- [ ] Controlla che siano stati creati jar, pom e checksum:
  ```bash
  find groucho-lab/src/test/resources/libs/nl -type f
  ```
  Output atteso (l'ordine può cambiare):
  ```
  .../libs/nl/tudelft/jpacman/jpacman-framework/maven-metadata-local.xml(.md5/.sha1)
  .../libs/nl/tudelft/jpacman/jpacman-framework/8.1.1/jpacman-framework-8.1.1.jar(.md5/.sha1)
  .../libs/nl/tudelft/jpacman/jpacman-framework/8.1.1/jpacman-framework-8.1.1.pom(.md5/.sha1)
  ```

> Se in futuro ricompili JPacman e reinstalli il jar con la **stessa versione**, Maven continuerà a
> usare la copia in cache in `~/.m2/repository/nl/tudelft/jpacman`. Cancella quella cartella oppure
> cambia `-Dversion` (e la versione nel pom).

---

## 2. Configurare il pom di `groucho-lab`

Il file è `groucho-lab/pom.xml`. Le modifiche sono tre.

### 2a. Dipendenza

- [ ] Nella sezione `<dependencies>`, subito **prima** del commento
  `<!-- custom jvm-serializer-FastJSONBenchmarkOnly jar -->`, aggiungi:
  ```xml
  		<!-- JPacman (subject of the demoPacman in-vivo tests): installed in the data-local repository -->
  		<dependency>
  			<groupId>nl.tudelft.jpacman</groupId>
  			<artifactId>jpacman-framework</artifactId>
  			<version>8.1.1</version>
  			<scope>test</scope>
  		</dependency>
  ```
  Lo scope `test` basta perché JPacman serve solo ai test, e la dipendenza deve stare fuori dal
  profilo: i sorgenti di test vengono compilati anche nella build di default.

### 2b. Escludere i test di pacman dalla build di default

Senza agent e senza il JSON giusto, `PacmanAnnotationTest_IT` fallirebbe, perché l'annotazione non
ci sarebbe. Va quindi escluso da `mvn clean install` e dalla CI, come i test `experiments.**`.

- [ ] Nel `maven-surefire-plugin` della sezione `<build>` principale (non quello dei profili),
  aggiungi l'ultima riga a `<excludes>`:
  ```xml
  					<excludes>
  						<exclude>it.cnr.iasi.saks.groucho.lab.instrument.test.experiments.oscache.testIssueCache236.**</exclude>
  						<exclude>it.cnr.iasi.saks.groucho.lab.instrument.test.experiments.fastjson.**</exclude>
  						<exclude>it.cnr.iasi.saks.groucho.lab.instrument.test.json.**</exclude>
  						<exclude>com.alibaba.json.bvt.**</exclude>
  						<exclude>it.cnr.iasi.saks.groucho.demoPacman.**</exclude>
  					</excludes>
  ```
- [ ] Nel `maven-failsafe-plugin` della stessa sezione `<build>` principale:
  ```xml
  					<excludes>
  						<exclude>it.cnr.iasi.saks.groucho.lab.instrument.test.experiments.**</exclude>
  						<exclude>it.cnr.iasi.saks.groucho.demoPacman.**</exclude>
  					</excludes>
  ```

### 2c. Profilo `pacmanProfile`

- [ ] Dentro `<profiles>`, subito **prima** del blocco
  `<!-- -->` + `<profile><id>osCacheExperimentsProfile</id>`, aggiungi:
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
  										-Dgroucho.config.file.location=${groucho-lab.build.directory}/../src/test/resources/demopacman/testingConfPacman.properties
  									</argLine>
  								</configuration>
  							</execution>
  						</executions>
  					</plugin>
  				</plugins>
  			</build>
  		</profile>

  ```

Cosa fa il profilo, come `osCacheExperimentsProfile`:
- salta i test unitari (surefire `skipTests`);
- con failsafe esegue `PacmanAnnotationTest_IT` sulla JRE strumentata di CROCHET (`jre-inst`);
- carica gli agent nell'ordine richiesto: **CROCHET** (checkpoint/rollback), poi **groucho-lab**
  (legge il JSON e aggiunge `@TestableInVivo`), poi **groucho-core** (vede l'annotazione e
  inietta la chiamata al test in-vivo);
- passa la configurazione con `-Dgroucho.config.file.location`.

L'esecuzione di default di failsafe resta attiva anche con il profilo, come per os-cache: oltre al
test di pacman vengono eseguiti anche gli altri `_IT` non esclusi (per esempio `SimpleTest_IT`).

- [ ] Controlla che il pom sia ancora valido:
  ```bash
  mvn -q -pl groucho-lab -PpacmanProfile validate && echo "pom ok"
  ```

---

## 3. JSON dei metodi da annotare e configurazione

I file vanno in `groucho-lab/src/test/resources/demopacman/`. In fase di build Maven li copia in
`target/test-classes/demopacman/`. L'agent legge il JSON **dal classpath**, quindi nel
`.properties` il percorso è `demopacman/model.json` e non un percorso su disco.

- [ ] Crea la cartella:
  ```bash
  mkdir -p groucho-lab/src/test/resources/demopacman
  ```
- [ ] Crea `groucho-lab/src/test/resources/demopacman/model.json`:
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
  Sono gli stessi metodi delle sessioni `gioco` (`Game.move`) e `fantasmi` (`Level.move`) di
  `lab-jpacman`. Per ogni voce:
  - `className`, `methodName`: il metodo da annotare. L'agent confronta solo nome della classe e del
    metodo, quindi vengono annotati **tutti** gli overload con quel nome;
  - `invivoTestClass`, `invivoTest`: la classe e il metodo che groucho-core invoca quando parte la
    sessione in-vivo;
  - `carvingDepth`: profondità con cui viene catturato lo stato;
  - `pauseOtherThreads`: se sospendere gli altri thread durante il test in-vivo.
- [ ] Crea `groucho-lab/src/test/resources/demopacman/testingConfPacman.properties`:
  ```properties
  # Configuration of the demoPacman tests (profile pacmanProfile of groucho-lab)

  # JSON with the methods to annotate: it is read from the CLASSPATH (target/test-classes), not from the filesystem
  groucho.lab.intrument.jsonFile=demopacman/model.json

  # Same governance manager as the os-cache experiments: the in-vivo test is activated with a configurable probability
  groucho.governance.manager.class=it.cnr.iasi.saks.groucho.performanceOverheadTest.TestGovernanceManager_ActivationWithProbability

  # Packages that the agents must not transform: the same as testingConfExperiments.properties, plus Guava (com/google)
  groucho.transformer.disable.classesList=org/objectweb/asm,com/fasterxml/jackson,org/apache/log4j,javax,org/mockito,com/sun,org/apache/commons/logging,org/jacoco,com/google
  ```
  Attenzione: la chiave è proprio `groucho.lab.intrument.jsonFile`, con `intrument` senza la
  "s". È il nome usato dal codice di groucho; corretto in `instrument` non verrebbe letto.

---

## 4. Classi di test nel package `demoPacman`

Il package è `it.cnr.iasi.saks.groucho.demoPacman`, quindi la cartella è
`groucho-lab/src/test/java/it/cnr/iasi/saks/groucho/demoPacman/`.

- [ ] Crea la cartella:
  ```bash
  mkdir -p groucho-lab/src/test/java/it/cnr/iasi/saks/groucho/demoPacman
  ```
- [ ] Crea `PacmanInvivoTestClass.java`. È la classe indicata in `invivoTestClass` nel JSON; per ora
  stampa solo l'oggetto strumentato e restituisce `true`. In seguito qui andrà la suite in-vivo vera:
  ```java
  package it.cnr.iasi.saks.groucho.demoPacman;

  import it.cnr.iasi.saks.groucho.common.Context;

  /**
   * In-vivo test class referenced by demopacman/model.json: groucho-core invokes
   * invivoTestMethod when an annotated JPacman method (Game.move, Level.move) runs
   * and the governance manager activates the in-vivo session.
   */
  public class PacmanInvivoTestClass {

  	public boolean invivoTestMethod(Context c) {
  		Object instrumentedObject = c.getInstrumentedObject();
  		System.out.println("[demoPacman] in-vivo test on: " + instrumentedObject.getClass().getCanonicalName());
  		return true;
  	}
  }
  ```
- [ ] Crea `PacmanAnnotationTest_IT.java`. Come `SimpleOSCacheTest_IT`, legge `@TestableInVivo`
  tramite reflection e la confronta con i valori del JSON. Controlla anche che un metodo non
  elencato (`Game.start`) **non** venga annotato:
  ```java
  package it.cnr.iasi.saks.groucho.demoPacman;

  import java.lang.reflect.Method;

  import org.junit.Assert;
  import org.junit.Test;

  import it.cnr.iasi.saks.groucho.annotation.TestableInVivo;
  import nl.tudelft.jpacman.board.Direction;
  import nl.tudelft.jpacman.board.Unit;
  import nl.tudelft.jpacman.game.Game;
  import nl.tudelft.jpacman.level.Level;
  import nl.tudelft.jpacman.level.Player;

  /**
   * Checks that the groucho-lab agent has annotated with @TestableInVivo the JPacman
   * methods listed in src/test/resources/demopacman/model.json, and only those.
   * It must run with the agents of the pacmanProfile (mvn -PpacmanProfile verify).
   */
  public class PacmanAnnotationTest_IT {
  	private static final String ORACLE_INVIVO_TEST_CLASS = "it.cnr.iasi.saks.groucho.demoPacman.PacmanInvivoTestClass";
  	private static final String ORACLE_INVIVO_TEST = "invivoTestMethod";
  	private static final int ORACLE_INVIVO_CARVING_DEPTH = 1;
  	private static final boolean ORACLE_INVIVO_PAUSE_OTHER_THREADS = false;

  	private TestableInVivo retrieveInvivoAnnotation(Class<?> c, String methodName, Class<?>... paramTypes) {
  		Method reflectedMethod = null;
  		try {
  			reflectedMethod = c.getMethod(methodName, paramTypes);
  		} catch (NoSuchMethodException | SecurityException e) {
  			Assert.fail(e.getMessage());
  		}
  		return reflectedMethod.getAnnotation(TestableInVivo.class);
  	}

  	private void checkAnnotation(Class<?> c, String methodName, Class<?>... paramTypes) {
  		TestableInVivo invivoAnnotation = this.retrieveInvivoAnnotation(c, methodName, paramTypes);

  		String errMessage = "the method:" + c.getCanonicalName() + "->" + methodName + " has not been tagged";
  		Assert.assertNotNull(errMessage, invivoAnnotation);

  		Assert.assertEquals(ORACLE_INVIVO_TEST_CLASS, invivoAnnotation.invivoTestClass());
  		Assert.assertEquals(ORACLE_INVIVO_TEST, invivoAnnotation.invivoTest());
  		Assert.assertEquals(ORACLE_INVIVO_CARVING_DEPTH, invivoAnnotation.carvingDepth());
  		Assert.assertEquals(ORACLE_INVIVO_PAUSE_OTHER_THREADS, invivoAnnotation.pauseOtherThreads());
  	}

  	@Test
  	public void gameMoveIsAnnotated() {
  		this.checkAnnotation(Game.class, "move", Player.class, Direction.class);
  	}

  	@Test
  	public void levelMoveIsAnnotated() {
  		this.checkAnnotation(Level.class, "move", Unit.class, Direction.class);
  	}

  	@Test
  	public void methodNotInTheModelIsNotAnnotated() {
  		TestableInVivo invivoAnnotation = this.retrieveInvivoAnnotation(Game.class, "start");
  		Assert.assertNull("Game.start is not in model.json but it has been tagged", invivoAnnotation);
  	}
  }
  ```
  Il nome deve finire con `_IT`: failsafe esegue solo le classi `*IT`, mentre surefire le ignora.

---

## 5. Controllare le annotazioni

### 5a. La build di default non è cambiata

- [ ] Esegui la build completa salvando l'output in un file:
  ```bash
  mvn clean install > build.log 2>&1; tail -n 20 build.log
  ```
  Deve finire con `BUILD SUCCESS`.
- [ ] Il test di pacman **non** deve essere stato eseguito (è escluso):
  ```bash
  grep -c 'Running it.cnr.iasi.saks.groucho.demoPacman' build.log || true     # atteso: 0
  ```
  `grep -c` stampa `0` ma, quando non trova nulla, termina con codice di uscita 1, che il terminale
  può mostrare come errore: `|| true` lo evita. Il risultato giusto è il numero stampato, `0`.

### 5b. Il profilo annota i metodi del JSON

- [ ] Esegui il profilo sul solo modulo groucho-lab:
  ```bash
  mvn -PpacmanProfile verify -pl groucho-lab
  ```
- [ ] Nell'output devono comparire le due righe dell'agent di groucho-lab:
  ```
  [...InvivoTestAnnotatorMethodVisitor] Annotating as it.cnr.iasi.saks.groucho.annotation.TestableInVivo - nl/tudelft/jpacman/game/Game.move([Lnl/tudelft/jpacman/level/Player;, Lnl/tudelft/jpacman/board/Direction;])
  [...InvivoTestAnnotatorMethodVisitor] Annotating as it.cnr.iasi.saks.groucho.annotation.TestableInVivo - nl/tudelft/jpacman/level/Level.move([Lnl/tudelft/jpacman/board/Unit;, Lnl/tudelft/jpacman/board/Direction;])
  ```
- [ ] E il risultato del test:
  ```
  Running it.cnr.iasi.saks.groucho.demoPacman.PacmanAnnotationTest_IT
  Tests run: 3, Failures: 0, Errors: 0, Skipped: 0 ... in it.cnr.iasi.saks.groucho.demoPacman.PacmanAnnotationTest_IT
  [INFO] BUILD SUCCESS
  ```
  Per filtrare solo le righe utili:
  ```bash
  mvn -PpacmanProfile verify -pl groucho-lab 2>&1 | grep -E 'Annotating|Running it|Tests run:|BUILD'
  ```
- [ ] Il report si trova in
  `groucho-lab/target/failsafe-reports/it.cnr.iasi.saks.groucho.demoPacman.PacmanAnnotationTest_IT.txt`.

### 5c. (Facoltativo) Il test si accorge se un metodo non è annotato

Serve a verificare che il test fallisca davvero quando il JSON è sbagliato.

- [ ] In `model.json` cambia `"methodName" : "move"` della voce `Level` in `"moveX"` e rilancia il
  profilo. Atteso: `Tests run: 3, Failures: 1`, con il messaggio
  `the method:nl.tudelft.jpacman.level.Level->move has not been tagged`.
- [ ] Ripristina `"move"` e rilancia: di nuovo `Failures: 0`.

---

## 6. Commit

- [ ] Controlla i file modificati:
  ```bash
  git status --short
  ```
  Atteso:
  ```
   M groucho-lab/pom.xml
  ?? groucho-lab/src/test/java/it/cnr/iasi/saks/groucho/demoPacman/
  ?? groucho-lab/src/test/resources/demopacman/
  ?? groucho-lab/src/test/resources/libs/nl/
  ```
- [ ] Aggiungi solo questi file. Evita `git add .`:
  ```bash
  git add groucho-lab/pom.xml \
          groucho-lab/src/test/java/it/cnr/iasi/saks/groucho/demoPacman \
          groucho-lab/src/test/resources/demopacman \
          groucho-lab/src/test/resources/libs/nl
  ```
- [ ] Fai il commit con `git commit` (senza `-m`) e scrivi il messaggio nell'editor, per esempio:
  ```
  Add JPacman to groucho-lab with the pacmanProfile

  - Install jpacman-framework 8.1.1 (only the nl.tudelft.jpacman classes,
    without the shaded Guava) in the data-local repository
    src/test/resources/libs and add it as a test dependency
  - Add pacmanProfile: runs PacmanAnnotationTest_IT on the CROCHET JRE with
    the CROCHET, groucho-lab and groucho-core agents and
    demopacman/testingConfPacman.properties
  - demopacman/model.json annotates Game.move and Level.move with
    @TestableInVivo, bound to PacmanInvivoTestClass.invivoTestMethod
  - Exclude the demoPacman package from the default surefire/failsafe runs
  ```
- [ ] Push: `git push`. La CI parte sul push di `feature/pacman` ed esegue la build di default
  (punto 5a). Il profilo pacman **non** viene eseguito in CI.

---

## 7. Catturare lo stato dei fantasmi durante una partita

Finora il test carica solo le classi di JPacman: nessun metodo annotato viene eseguito, quindi
nessuna sessione in-vivo parte. In questa sezione avvii una partita vera, senza interfaccia
grafica, e a ogni mossa di un fantasma la classe in-vivo cattura le posizioni di tutti i fantasmi.

In questa sezione i percorsi usano `demoPacman`, il nome che hai scelto per la cartella delle
risorse. Se hai seguito il tutorial alla lettera e la cartella è `demopacman`, adatta i percorsi.

### Come si muovono i fantasmi

In `nl.tudelft.jpacman.level.Level`, `Game.start()` chiama `Level.start()`, che chiama
`startNPCs()` e crea **un thread per ogni fantasma**. Ogni thread esegue periodicamente:

```
NpcMoveTask.run()                 (thread del fantasma)
   └─ Direction d = npc.nextMove()
   └─ Level.move(npc, d)          ← stesso metodo usato dal giocatore (Game.move → Level.move)
```

`Level.move(Unit, Direction)` è quindi il punto da cui passa **ogni** mossa, ed è già annotato in
`model.json`. Quando parte la sessione in-vivo, groucho-core passa alla classe in-vivo un `Context`
con:

| Dal `Context` | Contenuto per `Level.move(Unit, Direction)` |
|---|---|
| `getInstrumentedObject()` | il `Level`: tavola, fantasmi, giocatore |
| `getOtherReferencesInContext().get(0)` | lo `Unit` che sta per muoversi: un `Ghost` (Blinky, Pinky, Inky, Clyde) o il `Player` |
| `getOtherReferencesInContext().get(1)` | la `Direction` della mossa |

La sessione parte **prima** del corpo del metodo, quindi lo stato catturato è quello prima della
mossa. Lo stato si cattura nella classe in-vivo, `PacmanInvivoTestClass`: qui in seguito andrà la
suite da rieseguire.

### 7a. Classe in-vivo che cattura le posizioni dei fantasmi

- [ ] Sostituisci tutto il contenuto di
  `groucho-lab/src/test/java/it/cnr/iasi/saks/groucho/demoPacman/PacmanInvivoTestClass.java` con:
  ```java
  package it.cnr.iasi.saks.groucho.demoPacman;

  import java.util.ArrayList;
  import java.util.List;
  import java.util.Map;
  import java.util.TreeMap;

  import it.cnr.iasi.saks.groucho.common.Context;
  import nl.tudelft.jpacman.board.Board;
  import nl.tudelft.jpacman.board.Unit;
  import nl.tudelft.jpacman.level.Level;
  import nl.tudelft.jpacman.npc.Ghost;

  /**
   * In-vivo test class referenced by demoPacman/model.json: groucho-core invokes
   * invivoTestMethod when an annotated JPacman method (Game.move, Level.move) runs
   * and the governance manager activates the in-vivo session.
   *
   * For Level.move(Unit, Direction) the Context holds:
   *  - getInstrumentedObject(): the Level
   *  - getOtherReferencesInContext().get(0): the Unit that is about to move (a Ghost or the Player)
   *  - getOtherReferencesInContext().get(1): the Direction of the move
   */
  public class PacmanInvivoTestClass {

  	private static final List<String> GHOST_STATES = new ArrayList<String>();

  	public boolean invivoTestMethod(Context c) {
  		if (!(c.getInstrumentedObject() instanceof Level)) {
  			// Game.move: a move of the player, not handled here
  			return true;
  		}
  		Level level = (Level) c.getInstrumentedObject();
  		Object mover = c.getOtherReferencesInContext().get(0);
  		if (!(mover instanceof Ghost)) {
  			// Level.move invoked for Pac-Man
  			return true;
  		}

  		String state = mover.getClass().getSimpleName() + " moves " + c.getOtherReferencesInContext().get(1)
  				+ " --> " + carveGhostPositions(level.getBoard());
  		System.out.println("[demoPacman] captured state: " + state);
  		recordGhostState(state);

  		// ... here the test suite to re-run on the captured state

  		return true;
  	}

  	/**
  	 * @return the cell of every ghost on the board, by name (ordered), e.g. {Blinky=(13,11), Clyde=(15,14), ...}
  	 */
  	private static Map<String, String> carveGhostPositions(Board board) {
  		Map<String, String> positions = new TreeMap<String, String>();
  		for (int x = 0; x < board.getWidth(); x++) {
  			for (int y = 0; y < board.getHeight(); y++) {
  				for (Unit unit : board.squareAt(x, y).getOccupants()) {
  					if (unit instanceof Ghost) {
  						positions.put(unit.getClass().getSimpleName(), "(" + x + "," + y + ")");
  					}
  				}
  			}
  		}
  		return positions;
  	}

  	private synchronized static void recordGhostState(String state) {
  		GHOST_STATES.add(state);
  	}

  	public synchronized static List<String> getGhostStates() {
  		return new ArrayList<String>(GHOST_STATES);
  	}

  	public synchronized static void resetGhostStates() {
  		GHOST_STATES.clear();
  	}
  }
  ```
  Cosa fa:
  - ignora le mosse di Pac-Man (`Game.move`, oppure `Level.move` con un `Player`);
  - per le mosse dei fantasmi legge dal `Level` la cella di **tutti** i fantasmi, ordinati per
    nome, e la stampa con il fantasma che si muove e la direzione;
  - salva gli stati in una lista statica, che il test del passo 7b usa per le verifiche.

### 7b. Test che gioca una partita

`Launcher.makeGame()` crea gioco e livello dalla mappa predefinita (`board.txt`, inclusa nel jar)
**senza** aprire la finestra Swing, che verrebbe aperta da `launch()`.

- [ ] Crea `groucho-lab/src/test/java/it/cnr/iasi/saks/groucho/demoPacman/PacmanGhostsInvivo_IT.java`:
  ```java
  package it.cnr.iasi.saks.groucho.demoPacman;

  import java.util.List;

  import org.junit.Assert;
  import org.junit.Test;

  import it.cnr.iasi.saks.groucho.performanceOverheadTest.TestGovernanceManager_ActivationWithProbability;
  import nl.tudelft.jpacman.Launcher;
  import nl.tudelft.jpacman.game.Game;

  /**
   * Plays a JPacman game without UI: the ghosts move on their own threads and every move
   * goes through the annotated Level.move, which triggers an in-vivo session on
   * PacmanInvivoTestClass. It must run with the agents of the pacmanProfile.
   */
  public class PacmanGhostsInvivo_IT {
  	private static final long PLAY_MILLIS = 3000;
  	private static final String[] GHOSTS = { "Blinky", "Clyde", "Inky", "Pinky" };

  	@Test
  	public void ghostMovesTriggerInvivoSessions() throws InterruptedException {
  		// every annotated invocation activates an in-vivo session
  		TestGovernanceManager_ActivationWithProbability.setActivationProbability(1);
  		PacmanInvivoTestClass.resetGhostStates();

  		// makeGame() builds game and level from the default board.txt, without opening the Swing UI
  		Game game = new Launcher().makeGame();
  		game.start();
  		Thread.sleep(PLAY_MILLIS);
  		game.stop();

  		List<String> states = PacmanInvivoTestClass.getGhostStates();
  		System.out.println("[demoPacman] in-vivo sessions on ghost moves: " + states.size());

  		Assert.assertFalse("no in-vivo session has been triggered by a ghost move", states.isEmpty());
  		for (String ghost : GHOSTS) {
  			Assert.assertTrue("the captured state does not contain " + ghost + ": " + states.get(0),
  					states.get(0).contains(ghost + "="));
  		}
  	}
  }
  ```
  - `setActivationProbability(1)`: il governance manager del profilo,
    `TestGovernanceManager_ActivationWithProbability`, attiva la sessione in-vivo **a ogni** mossa.
    Va bene per una prova; per un esperimento abbassala, per esempio a `0.1`.
  - In 3 secondi i fantasmi fanno qualche decina di mosse. Il test verifica che almeno una abbia
    attivato una sessione e che lo stato catturato contenga tutti e quattro i fantasmi.
  - Il nome finisce con `_IT` ed è nel package `demoPacman`, quindi è già escluso dalla build di
    default (passo 2b).

### 7c. Aggiornare il profilo `pacmanProfile`

Le modifiche al pom sono due, entrambe nell'esecuzione `pacman` del profilo.

- [ ] Aggiungi il nuovo test a `<test>`, separando i nomi con una virgola e senza spazi:
  ```xml
  <test>it.cnr.iasi.saks.groucho.demoPacman.PacmanAnnotationTest_IT,it.cnr.iasi.saks.groucho.demoPacman.PacmanGhostsInvivo_IT</test>
  ```
- [ ] Nell'`<argLine>`, subito **dopo** la riga `-javaagent:${groucho-core.build.directory}/...`,
  aggiungi:
  ```
  -Xbootclasspath/p:${groucho-core.build.directory}/${groucho-core.build.finalName}.jar:${groucho-core.build.directory}/asm-all-5.0.3.jar
  ```
  L'`<argLine>` completo diventa:
  ```xml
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
  ```
  **Perché serve.** Quando la partita parte, groucho-core strumenta anche classi della JRE, per
  esempio quelle che gestiscono i thread dei fantasmi, inserendo chiamate alle proprie classi come
  `ThreadHarnessCallbackInvoker`. Le classi della JRE sono caricate dal bootstrap classloader, che
  non vede il classpath dell'applicazione: groucho-core e ASM devono quindi stare anche nel
  bootclasspath. Senza questa riga il test fallisce con
  `NoClassDefFoundError: it/cnr/iasi/saks/groucho/instrument/ThreadHarnessCallbackInvoker`.
  `lab-jpacman.sh` fa lo stesso.

### 7d. Verifica

- [ ] Il profilo usa il jar di groucho-core in `groucho-core/target`, che deve essere compilato
  (`mvn clean install` dalla radice almeno una volta). Poi:
  ```bash
  mvn -PpacmanProfile verify -pl groucho-lab > build.log 2>&1; tail -n 20 build.log
  ```
  Deve finire con `BUILD SUCCESS`.
- [ ] Controlla i risultati dei due test e il numero di sessioni:
  ```bash
  grep -E 'Running it.cnr.iasi.saks.groucho.demoPacman|Tests run:.*demoPacman|in-vivo sessions on ghost' build.log
  ```
  Atteso (il numero di sessioni cambia a ogni esecuzione, perché i fantasmi si muovono a caso):
  ```
  Running it.cnr.iasi.saks.groucho.demoPacman.PacmanGhostsInvivo_IT
  [demoPacman] in-vivo sessions on ghost moves: 24
  Tests run: 1, Failures: 0, Errors: 0, Skipped: 0, ... in it.cnr.iasi.saks.groucho.demoPacman.PacmanGhostsInvivo_IT
  Running it.cnr.iasi.saks.groucho.demoPacman.PacmanAnnotationTest_IT
  Tests run: 3, Failures: 0, Errors: 0, Skipped: 0, ... in it.cnr.iasi.saks.groucho.demoPacman.PacmanAnnotationTest_IT
  ```
- [ ] Guarda gli stati catturati:
  ```bash
  grep 'captured state' build.log | head
  ```
  Esempio reale:
  ```
  [demoPacman] captured state: Pinky moves NORTH --> {Blinky=(9,9), Clyde=(13,9), Inky=(11,7), Pinky=(11,9)}
  [demoPacman] captured state: Clyde moves WEST --> {Blinky=(9,9), Clyde=(13,9), Inky=(11,7), Pinky=(11,8)}
  [demoPacman] captured state: Inky moves EAST --> {Blinky=(9,9), Clyde=(12,9), Inky=(11,7), Pinky=(11,8)}
  ```
  Si vede l'effetto delle mosse: dopo `Pinky moves NORTH` Pinky passa da `(11,9)` a `(11,8)`, e
  dopo `Clyde moves WEST` Clyde passa da `(13,9)` a `(12,9)`.
- [ ] La build di default resta invariata: ripeti il passo 5a, che deve finire con `BUILD SUCCESS`
  e senza test `demoPacman` eseguiti.

### 7e. Limiti di questa versione

- Il JSON ha `"pauseOtherThreads" : false`: durante una sessione gli altri fantasmi continuano a
  muoversi, quindi le posizioni lette possono includere mosse avvenute nel frattempo. Per uno
  stato perfettamente coerente, `lab-jpacman` esegue la sessione dentro un `synchronized` sul
  `moveLock` del `Level`.
- Lo stato è una stringa costruita a mano. Il carving automatico di groucho-core (`StateCarver`,
  con profondità `carvingDepth`) serializza i campi del `Level`, ma con profondità 1 non arriva
  alle posizioni dei fantasmi, mentre con profondità maggiori percorre tutta la tavola ed è lento.
- Per attivare la sessione solo per stati nuovi (LSH) serve un governance manager che costruisca
  lo stato in `evaluateActivation`, come `GhostStateGovernanceManager` di `lab-jpacman`. Quei
  manager estendono `GovernanceManagerQueuedByHistory`, che esiste solo nel branch
  `feature/history-gm`.

### 7f. Commit

- [ ] Aggiungi i file e fai il commit con `git commit` (senza `-m`):
  ```bash
  git add groucho-lab/pom.xml groucho-lab/src/test/java/it/cnr/iasi/saks/groucho/demoPacman
  git commit
  ```
  Messaggio suggerito:
  ```
  Capture the ghost positions during a JPacman game in groucho-lab

  - PacmanInvivoTestClass: on each ghost move (Level.move with a Ghost)
    carve the cell of every ghost from the Level and record it
  - PacmanGhostsInvivo_IT: play a game without UI for 3 seconds with
    activation probability 1 and check that ghost moves trigger in-vivo
    sessions whose state contains all the ghosts
  - pacmanProfile: run the new test and put groucho-core and ASM on the
    bootclasspath, needed when groucho-core instruments JRE classes
  ```

---

## 8. Eseguire i test in-vivo e giocare con l'interfaccia grafica

Nella sezione 7 la classe in-vivo cattura lo stato ma non esegue test. Qui:
1. porti in groucho-lab la suite in-vivo che `lab-jpacman` usava sulla partita viva,
   `InVivoLiveGameSuite`;
2. la invochi dalla classe in-vivo, cioè dentro la sessione, sullo stato appena catturato;
3. giochi una partita vera con l'interfaccia grafica di JPacman, sotto gli agent di GROUCHO.

### I test della suite

`InVivoLiveGameSuite` sta nel tuo fork di JPacman
(`~/tesi/jpacman-framework/src/test/java/nl/tudelft/jpacman/invivo/`, commit `6e5fb91`). Non è un
test JUnit: verifica le regole del gioco **sul livello vivo**, senza fare mosse né copie, e stampa
una riga `[InvivoSuite] PASS|SKIP|FAIL <test> - <dettaglio>` per ogni test. SKIP significa che in
quello stato non c'era niente da verificare.

| Test | Cosa verifica |
|---|---|
| `nonSuMuro` | nessuna unità (Pac-Man o fantasma) si trova su un muro |
| `neiLimiti` | ogni unità è su una casella della griglia e ne risulta tra gli occupanti |
| `unitaUniche` | sulla tavola c'è esattamente un giocatore e ci sono esattamente i fantasmi del livello, ognuno in una sola casella |
| `mangiaPuntino` | nella casella di Pac-Man non è rimasto un puntino |
| `conservazione` | puntini rimasti + puntini mangiati (punteggio / 10) = puntini totali |
| `muroDavanti` | la prossima mossa scelta da un fantasma non porta contro un muro |
| `spostamentoLimitato` | la prossima mossa di un fantasma lo sposta di una sola casella |
| `wrapTunnel` | un fantasma che esce dal bordo nel tunnel rientra dal lato opposto, sulla stessa riga (SKIP se nessuno sta uscendo) |

Ha due punti d'ingresso:
- `runAll(Context)`: verifica il giocatore e **tutti** i fantasmi;
- `runOnMover(Context)`: verifica il giocatore e **solo il fantasma che si sta muovendo**, cioè il
  primo riferimento del `Context` di `Level.move`.

Il framework resta quello originale: la suite viene copiata in groucho-lab e non importata dal
fork, come la classe in-vivo e i test.

### 8a. Portare la suite in groucho-lab

- [ ] Copia il file nel package `demoPacman`:
  ```bash
  cp ~/tesi/jpacman-framework/src/test/java/nl/tudelft/jpacman/invivo/InVivoLiveGameSuite.java \
     groucho-lab/src/test/java/it/cnr/iasi/saks/groucho/demoPacman/
  ```
- [ ] Nel file copiato, cambia la prima riga:
  ```java
  package nl.tudelft.jpacman.invivo;
  ```
  in:
  ```java
  package it.cnr.iasi.saks.groucho.demoPacman;
  ```
- [ ] Nel commento sopra la classe, sostituisci le due righe
  ```
   * In-vivo suite for the rules of the game. It is not a JUnit test: GROUCHO invokes it by reflection,
   * as configured in lab-jpacman/model.json and lab-jpacman/model-fantasmi.json.
  ```
  con:
  ```
   * In-vivo suite for the rules of the game, ported from nl.tudelft.jpacman.invivo.InVivoLiveGameSuite
   * of the jpacman-framework fork (FrancescoAstolfiDev/jpacman-framework, commit 6e5fb91). It is not a
   * JUnit test: PacmanInvivoTestClass invokes it inside the in-vivo session, on the live level.
  ```
- [ ] Aggiungi i contatori dei risultati, che userà il test del passo 8c. Subito dopo la riga
  `private static final Map<Level, Integer> TOTAL_PELLETS = new WeakHashMap<>();` inserisci:
  ```java

      /** Outcomes of all the tests run so far in this JVM, read by PacmanGhostsInvivo_IT. */
      private static int passed;
      private static int skipped;
      private static int failed;
  ```
- [ ] Sostituisci il metodo `run(String test, Check body)` (nella parte `/* Support */`) con questa
  versione, che conta gli esiti, seguita dai tre metodi nuovi:
  ```java
      private void run(String test, Check body) {
          try {
              System.out.println(TAG + "PASS " + test + " - " + body.run());
              count(1, 0, 0);
          } catch (Skip e) {
              System.out.println(TAG + "SKIP " + test + " - " + e.getMessage());
              count(0, 1, 0);
          } catch (AssertionError | RuntimeException e) {
              System.out.println(TAG + "FAIL " + test + " - "
                      + (e instanceof AssertionError && e.getMessage() != null ? e.getMessage() : e));
              count(0, 0, 1);
          }
      }

      private static synchronized void count(int pass, int skip, int fail) {
          passed += pass;
          skipped += skip;
          failed += fail;
      }

      /** @return the outcomes so far: { passed, skipped, failed } */
      public static synchronized int[] outcomes() {
          return new int[] { passed, skipped, failed };
      }

      public static synchronized void resetOutcomes() {
          passed = 0;
          skipped = 0;
          failed = 0;
      }
  ```
  Il resto del file resta identico all'originale.
- [ ] Controlla le differenze con l'originale: devono essere solo package, commento e contatori.
  ```bash
  diff ~/tesi/jpacman-framework/src/test/java/nl/tudelft/jpacman/invivo/InVivoLiveGameSuite.java \
       groucho-lab/src/test/java/it/cnr/iasi/saks/groucho/demoPacman/InVivoLiveGameSuite.java
  ```

### 8b. Dove invocare la suite: `PacmanInvivoTestClass`

La suite va invocata **dentro la sessione in-vivo**, cioè da `invivoTestMethod`. È il punto in cui
groucho-core ha già fatto il checkpoint (CROCHET) e lo stato è quello prima della mossa. Dopo la
sessione CROCHET fa il rollback e la partita prosegue.

- [ ] Sostituisci tutto il contenuto di `PacmanInvivoTestClass.java` con:
  ```java
  package it.cnr.iasi.saks.groucho.demoPacman;

  import java.lang.reflect.Field;
  import java.util.ArrayList;
  import java.util.List;
  import java.util.Map;
  import java.util.TreeMap;

  import it.cnr.iasi.saks.groucho.common.Context;
  import nl.tudelft.jpacman.board.Board;
  import nl.tudelft.jpacman.board.Unit;
  import nl.tudelft.jpacman.game.Game;
  import nl.tudelft.jpacman.level.Level;
  import nl.tudelft.jpacman.npc.Ghost;

  /**
   * In-vivo test class referenced by demoPacman/model.json: groucho-core invokes
   * invivoTestMethod when an annotated JPacman method (Game.move, Level.move) runs
   * and the governance manager activates the in-vivo session.
   *
   * For Level.move(Unit, Direction) the Context holds:
   *  - getInstrumentedObject(): the Level
   *  - getOtherReferencesInContext().get(0): the Unit that is about to move (a Ghost or the Player)
   *  - getOtherReferencesInContext().get(1): the Direction of the move
   *
   * This is where the in-vivo tests are invoked: InVivoLiveGameSuite runs on the live level,
   * i.e. on the state captured right before the move.
   */
  public class PacmanInvivoTestClass {

  	private static final List<String> GHOST_STATES = new ArrayList<String>();

  	public boolean invivoTestMethod(Context c) {
  		if (c.getInstrumentedObject() instanceof Game) {
  			// Game.move: the same move reaches Level.move right after, where it is tested
  			return true;
  		}
  		Level level = (Level) c.getInstrumentedObject();
  		Object mover = c.getOtherReferencesInContext().get(0);

  		// The ghosts keep moving on their own threads (pauseOtherThreads is false): holding the lock
  		// of Level.move keeps the level still while the state is captured and the suite runs
  		synchronized (moveLock(level)) {
  			if (mover instanceof Ghost) {
  				String state = mover.getClass().getSimpleName() + " moves " + c.getOtherReferencesInContext().get(1)
  						+ " --> " + carveGhostPositions(level.getBoard());
  				System.out.println("[demoPacman] captured state: " + state);
  				recordGhostState(state);

  				// the player and only the ghost that is moving
  				new InVivoLiveGameSuite().runOnMover(c);
  			} else {
  				// a move of Pac-Man: the player and all the ghosts
  				new InVivoLiveGameSuite().runAll(c);
  			}
  		}
  		return true;
  	}

  	/**
  	 * @return the cell of every ghost on the board, by name (ordered), e.g. {Blinky=(13,11), Clyde=(15,14), ...}
  	 */
  	private static Map<String, String> carveGhostPositions(Board board) {
  		Map<String, String> positions = new TreeMap<String, String>();
  		for (int x = 0; x < board.getWidth(); x++) {
  			for (int y = 0; y < board.getHeight(); y++) {
  				for (Unit unit : board.squareAt(x, y).getOccupants()) {
  					if (unit instanceof Ghost) {
  						positions.put(unit.getClass().getSimpleName(), "(" + x + "," + y + ")");
  					}
  				}
  			}
  		}
  		return positions;
  	}

  	/** @return the private lock that Level.move holds while it moves a unit */
  	private static Object moveLock(Level level) {
  		try {
  			Field lock = Level.class.getDeclaredField("moveLock");
  			lock.setAccessible(true);
  			return lock.get(level);
  		} catch (ReflectiveOperationException e) {
  			throw new IllegalStateException(e);
  		}
  	}

  	private synchronized static void recordGhostState(String state) {
  		GHOST_STATES.add(state);
  	}

  	public synchronized static List<String> getGhostStates() {
  		return new ArrayList<String>(GHOST_STATES);
  	}

  	public synchronized static void resetGhostStates() {
  		GHOST_STATES.clear();
  	}
  }
  ```
  Rispetto alla sezione 7 cambia questo:
  - **mossa di un fantasma**: cattura lo stato e poi chiama `runOnMover`, che verifica il
    giocatore e quel fantasma;
  - **mossa di Pac-Man** (`Level.move` con il `Player`): chiama `runAll`, che verifica il giocatore
    e tutti i fantasmi. `Game.move` viene ignorato, perché la stessa mossa arriva subito dopo a
    `Level.move`;
  - **lock**: tutto avviene dentro `synchronized` sul `moveLock` privato del `Level`, letto per
    reflection, lo stesso lock che `Level.move` prende per spostare un'unità. Così, durante la
    sessione, gli altri fantasmi non possono muoversi e la suite vede uno stato coerente. Non c'è
    rischio di deadlock: la sessione parte all'inizio di `Level.move`, prima che il thread prenda
    il lock.

### 8c. Verificare la suite nel test automatico

- [ ] In `PacmanGhostsInvivo_IT.java`, subito dopo la riga
  `PacmanInvivoTestClass.resetGhostStates();` aggiungi:
  ```java
  		InVivoLiveGameSuite.resetOutcomes();
  ```
- [ ] Nello stesso file, dopo il ciclo `for (String ghost : GHOSTS) { ... }` alla fine del test,
  aggiungi:
  ```java

  		// the in-vivo suite has run on the live game, and no rule of the game has been broken
  		int[] outcomes = InVivoLiveGameSuite.outcomes();
  		System.out.println("[demoPacman] InVivoLiveGameSuite: pass=" + outcomes[0] + " skip=" + outcomes[1] + " fail=" + outcomes[2]);
  		Assert.assertTrue("InVivoLiveGameSuite has never run", outcomes[0] > 0);
  		Assert.assertEquals("some tests of InVivoLiveGameSuite failed (see the [InvivoSuite] FAIL lines)", 0, outcomes[2]);
  ```
- [ ] Esegui il profilo e controlla:
  ```bash
  mvn -PpacmanProfile verify -pl groucho-lab > build.log 2>&1; tail -n 5 build.log
  grep -E 'Tests run:.*demoPacman|in-vivo sessions on ghost|InVivoLiveGameSuite: pass' build.log
  grep -E '^\[InvivoSuite\] (PASS|SKIP|FAIL)' build.log | awk '{print $2, $3}' | sort | uniq -c
  ```
  Esito della verifica fatta durante la stesura (i numeri cambiano a ogni esecuzione):
  ```
  [demoPacman] in-vivo sessions on ghost moves: 30
  [demoPacman] InVivoLiveGameSuite: pass=202 skip=38 fail=0
  Tests run: 1, Failures: 0, Errors: 0, Skipped: 0, ... in it.cnr.iasi.saks.groucho.demoPacman.PacmanGhostsInvivo_IT
  Tests run: 3, Failures: 0, Errors: 0, Skipped: 0, ... in it.cnr.iasi.saks.groucho.demoPacman.PacmanAnnotationTest_IT

       31 PASS conservazione
       31 PASS mangiaPuntino
       27 PASS muroDavanti
       31 PASS neiLimiti
       31 PASS nonSuMuro
       27 PASS spostamentoLimitato
       31 PASS unitaUniche
        4 SKIP muroDavanti
        4 SKIP spostamentoLimitato
       31 SKIP wrapTunnel
  ```
  `wrapTunnel` è sempre SKIP in 3 secondi di partita: nessun fantasma arriva al tunnel. Nella
  partita con l'interfaccia grafica, più lunga, può succedere.

### 8d. Classe che avvia la partita con l'interfaccia grafica

`Launcher.launch()` (lo stesso `main` di JPacman) crea la finestra Swing con i pulsanti
**Start**/**Stop** e i tasti freccia. La classe seguente imposta prima la probabilità di
attivazione della sessione in-vivo, che di default è 0.5 ed è troppo alta per giocare fluidamente.

- [ ] Crea `groucho-lab/src/test/java/it/cnr/iasi/saks/groucho/demoPacman/PacmanGuiMain.java`:
  ```java
  package it.cnr.iasi.saks.groucho.demoPacman;

  import it.cnr.iasi.saks.groucho.performanceOverheadTest.TestGovernanceManager_ActivationWithProbability;
  import nl.tudelft.jpacman.Launcher;

  /**
   * Starts JPacman with its Swing UI, to play a game under the GROUCHO agents (see demo-pacman-gui.sh).
   * Every move goes through the annotated Level.move: with the given probability it activates an
   * in-vivo session on PacmanInvivoTestClass, which runs InVivoLiveGameSuite on the live game.
   *
   * Argument: the activation probability of the in-vivo session (default 0.1).
   */
  public class PacmanGuiMain {

  	private static final float DEFAULT_PROBABILITY = 0.1f;

  	public static void main(String[] args) {
  		float probability = args.length > 0 ? Float.parseFloat(args[0]) : DEFAULT_PROBABILITY;
  		TestGovernanceManager_ActivationWithProbability.setActivationProbability(probability);
  		System.out.println("[demoPacman] activation probability of the in-vivo session: " + probability);

  		new Launcher().launch();
  	}
  }
  ```
  Il nome non finisce con `Test`/`_IT`, quindi né surefire né failsafe la eseguono.

### 8e. Script di avvio

La partita va lanciata sulla JRE strumentata di CROCHET con i tre agent, come nel profilo: lo fa
uno script, sul modello di `lab-jpacman.sh`.

- [ ] Crea `groucho-lab/demo-pacman-gui.sh`:
  ```bash
  #!/bin/bash
  #
  # Plays JPacman with its Swing UI under the GROUCHO agents. Every move goes through the annotated
  # Level.move: with probability p it activates an in-vivo session on PacmanInvivoTestClass, which
  # captures the state and runs InVivoLiveGameSuite on the live game.
  #
  # Order of the agents (as in the pacmanProfile of the pom):
  #   1. CROCHET       checkpoint/rollback
  #   2. groucho-lab   reads demoPacman/model.json and adds @TestableInVivo
  #   3. groucho-core  sees the annotation and injects the call to the in-vivo test
  #
  #   ./demo-pacman-gui.sh [p]      p = activation probability of the in-vivo session (default 0.1)
  #
  # Prerequisites (from the root of the repository, with JDK 8):
  #   mvn clean install
  #   mvn -PpacmanProfile verify -pl groucho-lab     (compiles the demoPacman classes in target/test-classes)
  #
  # The whole output goes to target/demo-pacman-gui.log; the terminal only shows the
  # captured states and the outcomes of the suite.

  HERE="$(cd "$(dirname "$0")" && pwd)"
  ROOT="$(dirname "$HERE")"
  CROCHET="$ROOT/groucho-crochet/target"
  CORE="$ROOT/groucho-core/target"
  LAB="$HERE/target"
  CRIJ_JAR="$CROCHET/CRIJ-0.0.1-SNAPSHOT.jar"
  CORE_JAR="$CORE/groucho-core-1.0-SNAPSHOT.jar"
  LAB_JAR="$LAB/groucho-lab-1.0-SNAPSHOT.jar"
  CONFIG="$HERE/src/test/resources/demoPacman/testingConfPacman.properties"
  LOG="$LAB/demo-pacman-gui.log"
  PROBABILITY="${1:-0.1}"

  for f in "$CROCHET/jre-inst/bin/java" "$CRIJ_JAR" "$CORE_JAR" "$LAB_JAR" "$CONFIG" \
  	"$LAB/dependency/jpacman-framework-8.1.1.jar" \
  	"$LAB/test-classes/it/cnr/iasi/saks/groucho/demoPacman/PacmanGuiMain.class"; do
  	if [ ! -e "$f" ]; then
  		echo "Missing file: $f (see the prerequisites at the top of this script)" >&2
  		exit 1
  	fi
  done

  "$CROCHET/jre-inst/bin/java" \
  	-Xmx4G -agentpath:"$CROCHET/libtagging.so" \
  	-javaagent:"$CRIJ_JAR" \
  	-Xbootclasspath/p:"$CRIJ_JAR" \
  	-javaagent:"$LAB_JAR" \
  	-javaagent:"$CORE_JAR" \
  	-Xbootclasspath/p:"$CORE_JAR:$CORE/asm-all-5.0.3.jar" \
  	-Dgroucho.config.file.location="$CONFIG" \
  	-cp "$LAB/test-classes:$LAB/classes:$LAB/dependency/*" \
  	it.cnr.iasi.saks.groucho.demoPacman.PacmanGuiMain "$PROBABILITY" 2>&1 \
  	| tee "$LOG" \
  	| grep --line-buffered -E '^\[demoPacman\]|^\[InvivoSuite\]|^Exception in|^Caused by'
  ```
- [ ] Rendilo eseguibile:
  ```bash
  chmod +x groucho-lab/demo-pacman-gui.sh
  ```

Cosa usa lo script:
- `groucho-lab/target/test-classes`: le classi `demoPacman` e `demoPacman/model.json`, letto dal
  classpath;
- `groucho-lab/target/dependency`: le dipendenze di groucho-lab, tra cui il jar di JPacman e il jar
  di test di groucho-core con `TestGovernanceManager_ActivationWithProbability`. Maven le copia lì
  durante `install` o `verify` (fase `prepare-package`);
- `demoPacman/testingConfPacman.properties`: la stessa configurazione del profilo.

### 8f. Giocare

- [ ] Compila tutto (con il JDK 8, dalla radice del repository):
  ```bash
  mvn -PpacmanProfile verify -pl groucho-lab
  ```
  Se hai appena fatto `mvn clean` dalla radice, prima esegui `mvn clean install`.
- [ ] Avvia la partita, per esempio con probabilità 0.2:
  ```bash
  ./groucho-lab/demo-pacman-gui.sh 0.2
  ```
  Su WSL la finestra compare tramite WSLg (`DISPLAY=:0`); su Linux nativo serve un desktop grafico.
  L'avvio richiede qualche secondo, perché gli agent strumentano le classi mentre vengono caricate.
- [ ] Nella finestra premi **Start**, poi muovi Pac-Man con i **tasti freccia**. **Stop** mette
  in pausa; per uscire chiudi la finestra (oppure `Ctrl+C` nel terminale).
- [ ] Nel terminale, a ogni sessione attivata, compaiono lo stato catturato e gli esiti della suite:
  ```
  [demoPacman] captured state: Pinky moves NORTH --> {Blinky=(9,9), Clyde=(13,9), Inky=(11,7), Pinky=(11,9)}
  [InvivoSuite] suite invocata da nl/tudelft/jpacman/level/Level.move per Pinky
  [InvivoSuite] PASS nonSuMuro - 2 unita'
  [InvivoSuite] PASS neiLimiti - 2 unita'
  ...
  [InvivoSuite] SKIP wrapTunnel - nessun fantasma sta per uscire dal bordo
  ```
  Le mosse di Pac-Man producono `suite invocata da nl/tudelft/jpacman/level/Level.move` senza
  `per <fantasma>`, perché in quel caso la suite verifica tutti i fantasmi.
- [ ] Dopo la partita, riepilogo degli esiti dal log completo:
  ```bash
  grep -E '^\[InvivoSuite\] (PASS|SKIP|FAIL)' groucho-lab/target/demo-pacman-gui.log | awk '{print $2, $3}' | sort | uniq -c
  grep '^\[InvivoSuite\] FAIL' groucho-lab/target/demo-pacman-gui.log     # atteso: nessuna riga
  ```

Durante la stesura ho provato lo script: la finestra si apre sotto gli agent senza errori, con le
classi dell'interfaccia (`PacManUI`, `BoardPanel`, `ScorePanel`, `PacKeyListener`) strumentate.
Non ho potuto premere Start e giocare: le sessioni durante la partita vera le verifichi tu. Il
percorso del codice è comunque lo stesso del test automatico 8c, che è stato verificato.

### 8g. Commit

- [ ] Aggiungi i file. Il log è in `target/`, quindi è già ignorato:
  ```bash
  git add groucho-lab/demo-pacman-gui.sh groucho-lab/src/test/java/it/cnr/iasi/saks/groucho/demoPacman
  git status --short
  git commit
  ```
  Messaggio suggerito:
  ```
  Run the in-vivo suite on the live JPacman game, also with the UI

  - InVivoLiveGameSuite: ported from the jpacman-framework fork (commit
    6e5fb91) into demoPacman, with counters of the outcomes
  - PacmanInvivoTestClass: inside the in-vivo session, holding the moveLock
    of the Level, capture the ghost positions and run the suite: runOnMover
    for a ghost move, runAll for a move of Pac-Man
  - PacmanGhostsInvivo_IT: check that the suite runs with no failures
  - PacmanGuiMain and demo-pacman-gui.sh: play JPacman with its Swing UI
    under the CROCHET, groucho-lab and groucho-core agents
  ```

---

## Problemi frequenti

| Sintomo | Causa probabile | Soluzione |
|---|---|---|
| `Could not find artifact nl.tudelft.jpacman:jpacman-framework:jar:8.1.1` | jar non installato in `src/test/resources/libs`, oppure `-DlocalRepositoryPath` sbagliato | ripeti il passo 1 dalla radice del repository e controlla con `find` |
| `package nl.tudelft.jpacman... does not exist` in compilazione | manca la dipendenza (2a) | aggiungi la dipendenza nella sezione `<dependencies>` principale, non nel profilo |
| `FileNotFoundException: File not found: demopacman/model.json` | JSON non nel classpath o percorso sbagliato nel `.properties` | il file deve stare in `src/test/resources/demopacman/` e la chiave deve essere `groucho.lab.intrument.jsonFile` |
| `has not been tagged` ma nessuna riga `Annotating as` | l'agent di groucho-lab non legge il JSON giusto | controlla il percorso in `-Dgroucho.config.file.location` nel profilo |
| `PacmanAnnotationTest_IT` fallisce durante `mvn clean install` | il package non è escluso nella build di default | ripeti il passo 2b (sia surefire sia failsafe) |
| `.../jre-inst/bin/java: No such file or directory` | groucho-crochet non è stato compilato | esegui prima `mvn clean install` dalla radice |
| errori su `sun.misc.Unsafe` / `rt.jar` | Maven gira con Java 11+ | imposta `JAVA_HOME` sul JDK 8 (prerequisiti) |
| `NoClassDefFoundError: .../ThreadHarnessCallbackInvoker` in `PacmanGhostsInvivo_IT` | groucho-core non è nel bootclasspath | aggiungi la riga `-Xbootclasspath/p:...groucho-core...asm-all-5.0.3.jar` del passo 7c |
| `no in-vivo session has been triggered by a ghost move` | la partita non è partita o le sessioni non si attivano | controlla che nel log ci siano righe `Annotating as ... Level.move` e che il test chiami `setActivationProbability(1)` |
| `demo-pacman-gui.sh`: `Missing file: .../PacmanGuiMain.class` o `.../dependency/jpacman-framework-8.1.1.jar` | groucho-lab non è compilato o `target/dependency` non è stato riempito | esegui `mvn -PpacmanProfile verify -pl groucho-lab` (passo 8f) |
| la finestra non si apre: `HeadlessException` o `Can't connect to X11` | nessun display grafico | su WSL aggiorna WSL per avere WSLg (`echo $DISPLAY` deve dare `:0`); via SSH serve l'inoltro X11 |
| la finestra si apre ma nel terminale non compare niente | il gioco non è avviato, o la probabilità è bassa | premi **Start** e muovi Pac-Man; prova con `./groucho-lab/demo-pacman-gui.sh 1` |
| il gioco scatta durante la partita | ogni sessione esegue la suite tenendo fermo il livello | abbassa la probabilità (per esempio `0.05`) |
