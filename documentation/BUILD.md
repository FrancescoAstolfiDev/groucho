# Build di GROUCHO: configurazione e correzioni

> Questo documento descrive cosa è stato necessario per eseguire correttamente la build completa di GROUCHO (`mvn clean install`, test compresi), in locale e su GitHub Actions.
> Punto di partenza: commit `f650976` del repository [IASI-SAKS/groucho](https://github.com/IASI-SAKS/groucho).
> Risultato: build completa riuscita in locale, tutti e 7 i moduli `SUCCESS`, circa 4 minuti.

## Indice
1. [Ambiente richiesto](#1-ambiente-richiesto)
2. [Struttura della build](#2-struttura-della-build)
3. [Correzioni al codice](#3-correzioni-al-codice)
4. [Build su GitHub Actions](#4-build-su-github-actions)
5. [File esclusi dal repository](#5-file-esclusi-dal-repository)
6. [Comandi utili](#6-comandi-utili)
7. [Problemi noti e diagnosi](#7-problemi-noti-e-diagnosi)

---

## 1. Ambiente richiesto

| Componente | Versione usata | Perché serve |
|---|---|---|
| Ubuntu (WSL2) | 24.04 | ambiente di riferimento |
| **JDK** | **OpenJDK 8** (`/usr/lib/jvm/java-8-openjdk-amd64`) | CROCHET strumenta il JRE di `$JAVA_HOME` |
| Maven | 3.8.7 (pacchetto apt di Ubuntu 24.04) | build multi-modulo |
| Python | 3.12 + `python3-dev` + `python3-pip` | compilazione di JEP e script LSH |
| gcc / make | `build-essential` | libreria nativa di CROCHET (`libtagging.so`) e JEP |
| git | qualsiasi | `groucho-crochet` clona CROCHET da GitHub durante la build |

### 1.1 JDK 8 obbligatorio

Il modulo `groucho-crochet` esegue `instrumentJRE.sh`, che lancia CRIJ sul JRE indicato da `$JAVA_HOME` e produce un JRE strumentato in `groucho-crochet/target/jre-inst`. Lo script presuppone la struttura di un JDK 8:
- esiste `jre/lib/rt.jar`, con tutte le classi della libreria standard in un unico JAR;
- esiste la sottocartella `jre/` (lo script fa `chmod` su `jre-inst/jre/bin` e `jre-inst/jre/lib`).

Da Java 9 in poi `rt.jar` non esiste più (moduli `jmods`), quindi la strumentazione non può funzionare.

Sul sistema il Java predefinito può essere un altro (11, 17 o 21). Per impostare il JDK 8:

**Installazione**, se manca:
```bash
ls /usr/lib/jvm                          # deve esserci java-8-openjdk-amd64
sudo apt-get install openjdk-8-jdk
```

**Solo per il terminale corrente**, prima di ogni build:
```bash
export JAVA_HOME=/usr/lib/jvm/java-8-openjdk-amd64
export PATH=$JAVA_HOME/bin:$PATH
```

**Solo per un comando**, senza cambiare il resto del terminale:
```bash
JAVA_HOME=/usr/lib/jvm/java-8-openjdk-amd64 mvn test
```

**Per tutti i nuovi terminali, con `~/.bashrc`**: apri il file (`nano ~/.bashrc`) e aggiungi **in fondo**, dopo eventuali altri `export JAVA_HOME`:

```bash
# JDK: jdk8 e jdk21 cambiano versione nel terminale corrente
usa_jdk() {
  export JAVA_HOME=/usr/lib/jvm/java-$1-openjdk-amd64
  export PATH=$JAVA_HOME/bin:$PATH
}
alias jdk8='usa_jdk 8'
alias jdk21='usa_jdk 21'

usa_jdk 8    # JDK predefinito dei nuovi terminali
```

Poi ricaricalo:

```bash
source ~/.bashrc
```

Da quel momento ogni nuovo terminale parte con il JDK 8; per passare all'altro basta `jdk21`, per tornare `jdk8`. Il predefinito vale per tutti i progetti: se lavori più spesso con il JDK 21, scrivi `usa_jdk 21` nell'ultima riga e lancia `jdk8` prima di lavorare su questo progetto.

**Verifica:**
```bash
echo $JAVA_HOME   # /usr/lib/jvm/java-8-openjdk-amd64
java -version     # 1.8.0_...
javac -version    # javac 1.8.0_...
mvn -v            # "Java version: 1.8.0_..."
```
Conta soprattutto `mvn -v`: Maven usa `JAVA_HOME`. `sudo update-alternatives --config java` cambia il `java` di sistema, ma non ha effetto su Maven se `JAVA_HOME` è impostato. Con la forma "solo per un comando" verificare con `JAVA_HOME=/usr/lib/jvm/java-8-openjdk-amd64 mvn -v`.

**IntelliJ IDEA** non usa l'`export` del terminale per le proprie esecuzioni:
- **Maven:** *Settings → Build, Execution, Deployment → Build Tools → Maven → Runner → JRE*: Java 8.
- **Progetto:** *File → Project Structure → Project → SDK*: Java 8.

Lo stesso JDK serve per **jpacman-framework**: con Java 21 la sua build fallisce, perché JaCoCo 0.8.1 manda in crash la JVM dei test (`Class java/lang/UnknownError could not be instrumented`, `Tests run: 0`).

### 1.2 Python e strumenti nativi

```bash
sudo apt-get install python3-dev python3-pip build-essential
```

- `lsh-invivo` installa **JEP** (Java Embedded Python) e **xxhash** con `pip install -t target/jep-inst`. JEP si compila da sorgente: servono gli header di Python (`python3-dev`), gcc e gli header JNI del JDK, trovati tramite `$JAVA_HOME`.
- Ai test, la libreria nativa di JEP (`jep.cpython-312-x86_64-linux-gnu.so`) viene caricata con `-Djava.library.path=target/jep-inst/jep/` e si collega a `libpython3.12.so`.
- Su Ubuntu 24.04 il Python di sistema è marcato *externally managed* (PEP 668). `pip install -t <cartella>` è comunque consentito, quindi non serve un virtualenv.

---

## 2. Struttura della build

Ordine dei moduli nel reactor:

| # | Modulo | Cosa produce | Note |
|---|---|---|---|
| 1 | `groucho` | POM padre | — |
| 2 | `groucho-crochet` | `CRIJ-0.0.1-SNAPSHOT.jar`, `libtagging.so`, `target/jre-inst` | clona CROCHET (`gulyx/crochet`, branch `groucho-dependency-branch`) con `maven-scm-plugin` e lo compila con un **Maven annidato** |
| 3 | `groucho-core` | agente Java (`Premain-Class`), JAR dei test | i test girano sul JRE strumentato |
| 4 | `lsh-invivo` | JAR + script `lshinvivo.py` | installa JEP e xxhash con pip |
| 5 | `groucho-lsh-rest` | servizio Spring Boot + client REST | i test d'integrazione avviano il server |
| 6 | `groucho-lab` | agente per annotazioni da JSON | — |
| 7 | `groucho-sonar` | report JaCoCo aggregato | usato con `-PqaProfile` |

---

## 3. Correzioni al codice

### 3.1 `groucho-crochet/pom.xml`: test d'integrazione di CROCHET

**Errore:**
```
JUnit Version 4.11 is not supported
```

**Causa.** `maven-scm-plugin` (goal `bootstrap`) clona CROCHET ed esegue al suo interno un Maven annidato con il goal `install`. Il POM di CROCHET non fissa la versione di `maven-failsafe-plugin`, quindi Maven risolve l'ultima disponibile (3.6.0), che non supporta più JUnit 4.11 usato dai test d'integrazione di CROCHET. Il POM di CROCHET non si può modificare, perché viene clonato da GitHub a ogni build.

**Correzione:** saltare i test d'integrazione **solo** nella build annidata di CROCHET, passando l'opzione al Maven annidato:
```diff
-                    <goals>install</goals>
+                    <goals>install,-DskipITs</goals>
```
Inoltre `junit.version` del modulo è stata portata da 4.0 a 4.12:
```diff
-        <junit.version>4.0</junit.version>
+        <junit.version>4.12</junit.version>
```

I test di GROUCHO restano tutti attivi. Si salta solo la suite d'integrazione di CROCHET, una dipendenza esterna.

### 3.2 `lsh-invivo/pom.xml`: versione di JEP allineata

**Errore:** crash della JVM durante i test di `lsh-invivo`:
```
# A fatal error has been detected by the Java Runtime Environment:
#  SIGSEGV ...
```

**Causa.** JEP ha due parti che devono avere **la stessa versione**:
- il JAR Java (`black.ninia:jep`), dipendenza Maven fissata a `3.9.0`;
- la libreria nativa, installata da pip con `pip install jep` **senza versione**, quindi l'ultima disponibile (4.x).

Il JAR 3.9 chiamava funzioni native con firme diverse da quelle della libreria 4.x, e la JVM andava in crash.

**Correzione:** stessa versione da entrambe le parti, usando una sola proprietà:
```diff
-		<jep-version>3.9.0</jep-version>
+		<jep-version>4.3.2</jep-version>
```
```diff
-								<argument>jep</argument>
+								<argument>jep==${jep-version}</argument>
```
La 4.3.2 è stata scelta perché si compila con Python 3.12. La 3.9.0 non supporta le versioni recenti di Python.

### 3.3 `lsh-invivo/py/lshinvivo.py`: compatibilità con xxhash ≥ 2.0

**Errore:**
```
TypeError: Strings must be encoded before hashing
```

**Causa.** Lo script passa stringhe Python (`str`) a `xxhash.xxh64(...)`. Fino a xxhash 1.x le stringhe venivano codificate automaticamente; da xxhash 2.0 serve un oggetto `bytes`. pip installa xxhash senza versione, quindi l'ultima (4.x).

**Correzione:** un helper che codifica in UTF-8 come faceva xxhash 1.x, usato al posto di tutte le chiamate dirette:
```python
def _xxh64(x, seed=0):
    # xxhash >= 2.0 no longer accepts str: encode it as xxhash 1.x did
    if isinstance(x, str):
        x = x.encode('utf-8')
    return xxhash.xxh64(x, seed=seed)
```
Sostituite tutte le occorrenze `xxhash.xxh64(` → `_xxh64(` in `hash_family`, `LSH_candidates`, `add_to_bucket` e `get_signature`. Gli hash prodotti sono identici a quelli di xxhash 1.x, quindi i file `bucket.data` già esistenti restano compatibili.

### 3.4 `lsh-invivo/pom.xml`: una JVM per ogni classe di test

**Errore:** fallimento di `LSHInvivoJepWorkerBasicParallelTest` (e di altri test, a seconda dell'ordine):
```
jep.JepException: Invalid thread access.
```

**Causa.** In `LSHInvivoJep` l'interprete Python è un campo **statico** (`JEP_INTERPRETER`), e un interprete JEP può essere usato **solo dal thread che l'ha creato**. Surefire per default riusa la stessa JVM per tutte le classi di test: l'interprete creato da una classe sopravvive e viene poi usato da un thread diverso in un'altra classe.

**Correzione:** una JVM nuova per ogni classe di test:
```diff
 				<configuration>
+<!-- 					The JEP interpreter is static and bound to the thread that created it: run each test class in a fresh JVM -->
+					<reuseForks>false</reuseForks>
```
I test di `lsh-invivo` diventano un po' più lenti (avvio di una JVM per classe), ma sono indipendenti dall'ordine di esecuzione.

### 3.5 `groucho-core/pom.xml`: plugin dichiarato due volte

**Errore** (solo con Maven 3.9, ad esempio su GitHub Actions):
```
[ERROR] 'build.plugins.plugin.(groupId:artifactId)' must be unique but found
        duplicate declaration of plugin org.apache.maven.plugins:maven-jar-plugin @ line 137
```

**Causa.** `maven-jar-plugin` compariva due volte nello stesso `<plugins>`:
1. con la `configuration` che inserisce il MANIFEST dell'agente (`Premain-Class: it.cnr.iasi.saks.groucho.instrument.Premain`);
2. con l'`execution` del goal `test-jar`, che produce `groucho-core-1.0-SNAPSHOT-tests.jar`.

Maven 3.8.7 segnala solo un warning e unisce le due dichiarazioni, Maven 3.9 si ferma con un errore.

**Correzione:** un'unica dichiarazione con entrambe le parti:
```diff
                 <configuration>
                     <archive>
                         <manifestFile>${basedir}/resources/META-INF/MANIFEST.MF</manifestFile>
                     </archive>
                 </configuration>
-        </plugin>
-        <plugin>
-            <groupId>org.apache.maven.plugins</groupId>
-            <artifactId>maven-jar-plugin</artifactId>
-            <version>${maven-jar-plugin.version}</version>
         	<executions>
```

**Verifiche fatte dopo la modifica:**
- `mvn validate` non segnala più errori su nessun modulo;
- vengono prodotti sia `groucho-core-1.0-SNAPSHOT.jar` sia `groucho-core-1.0-SNAPSHOT-tests.jar`;
- il MANIFEST contiene ancora `Premain-Class`;
- la demo `groucho-core/invivo-demo.sh` stampa ancora `esito: true`.

### 3.6 Riepilogo

| File | Modifica | Errore risolto |
|---|---|---|
| `groucho-crochet/pom.xml` | `install,-DskipITs`; JUnit 4.12 | `JUnit Version 4.11 is not supported` |
| `lsh-invivo/pom.xml` | JEP 4.3.2 su JAR e pip | SIGSEGV della JVM |
| `lsh-invivo/py/lshinvivo.py` | helper `_xxh64` | `Strings must be encoded before hashing` |
| `lsh-invivo/pom.xml` | `reuseForks=false` | `Invalid thread access` |
| `groucho-core/pom.xml` | un solo `maven-jar-plugin` | `must be unique ... maven-jar-plugin` (Maven 3.9) |

---

## 4. Build su GitHub Actions

File: `.github/workflows/ci.yml`. Parte a ogni push o pull request su `master`, oppure a mano da **Actions → Run workflow**.

| Passo | Cosa fa | Perché |
|---|---|---|
| `runs-on: ubuntu-24.04` | runner con versione fissa | stesso Python 3.12 della WSL; con `ubuntu-latest` Python cambierebbe alla prossima versione di Ubuntu |
| `env: MAVEN_OPTS=-Xms1024m -Xmx2g`, `MAVEN_SKIP_RC=true` | memoria per Maven | ripreso da `.travis.yml` (senza `-XX:MaxPermSize`, ignorato da Java 8) |
| Setup JDK 8 | `actions/setup-java`, Temurin 8, cache Maven | imposta `JAVA_HOME` per CROCHET e JEP |
| Install Python and native build tools | `python3-dev`, `python3-pip`, `build-essential` | compilazione di JEP e `libtagging.so` |
| Setup Maven 3.8.7 | scarica Maven 3.8.7 e lo mette prima nel `PATH` | il runner ha Maven 3.9, più severo sui POM e con versioni dei plugin diverse; vale anche per il Maven annidato di CROCHET |
| Build and test | `mvn -B -ntp clean install` | build completa con test unitari e d'integrazione |
| Coverage | `mvn -PqaProfile -Dgroucho-core.test.excludes="**/carvingStateTests/*" verify` | stesso passo `after_success` di `.travis.yml` |
| Upload coverage report | allega `groucho-sonar/target/site/jacoco-aggregate/` | report JaCoCo scaricabile |
| Upload test reports (solo se fallisce) | allega `surefire-reports` e `failsafe-reports` | diagnosi senza rieseguire |

**Differenze rispetto a `.travis.yml`.** Il file Travis è rimasto nel repository, ma sulla fork non viene eseguito. Rispetto a Travis:
- Oracle JDK 8 è sostituito da Temurin 8;
- l'invio a SonarCloud non c'è, perché richiede il token del gruppo IASI-SAKS;
- un fallimento del passo di copertura rende rossa l'esecuzione (su Travis `after_success` non cambiava l'esito).

**Stato.** Al momento della stesura non è ancora stata osservata un'esecuzione completa riuscita su GitHub. Un possibile punto critico è la strumentazione del JRE: in locale CROCHET strumenta l'OpenJDK 8 di Ubuntu, sul runner Temurin 8. Se fallisce lì, si può installare `openjdk-8-jdk` con apt e puntarci `JAVA_HOME`.

---

## 5. File esclusi dal repository

`.gitignore` aggiunto nella radice:
```
target/        # output di build di tutti i moduli (centinaia di MB)
.idea/         # configurazione di IntelliJ
*.iml
bucket.data    # dati LSH generati dai test (nella directory di lavoro)
count.data
C:*            # cartella creata per errore da una build con un percorso Windows
```

---

## 6. Comandi utili

```bash
export JAVA_HOME=/usr/lib/jvm/java-8-openjdk-amd64

# build completa con tutti i test (circa 4 minuti)
mvn clean install

# solo groucho-core, senza eseguire i test (le classi di test vengono comunque compilate)
mvn install -pl groucho-core -DskipTests

# un solo modulo con i suoi test
mvn -pl lsh-invivo test

# controllo dei POM senza compilare
mvn validate
```

**Da evitare:**
- `-Dmaven.test.skip=true`: salta anche la **compilazione** dei test, e le demo in-vivo (`invivoDemo`, `invivoDemoJson`) stanno nei sorgenti di test;
- `-Darguments="-DskipTests"`: `-Darguments` vale solo per `maven-release-plugin`, in una build normale viene ignorato.

**Demo dopo la build:**
```bash
cd groucho-core && ./invivo-demo.sh          # versione con annotazione @TestableInVivo
cd groucho-lab  && ./invivo-demo-json.sh     # versione con annotazione da JSON
./invivo-demo.sh debug                       # attende il debugger (JDWP) sulla porta 5005
```
`debug` va scritto esattamente così. Ad esempio `debug.`, con un punto finale, non attiva il debugger.

---

## 7. Problemi noti e diagnosi

| Sintomo | Causa probabile | Cosa controllare |
|---|---|---|
| `instrumentJRE.sh` fallisce, `rt.jar` non trovato | `JAVA_HOME` non punta a un JDK 8 | `echo $JAVA_HOME`, `mvn -v` |
| pip fallisce nella compilazione di JEP | mancano `python3-dev` o gcc, oppure `JAVA_HOME` non è impostato | `dpkg -l python3-dev build-essential` |
| SIGSEGV nei test di `lsh-invivo` | versioni di JEP diverse fra JAR e libreria nativa | `ls lsh-invivo/target/jep-inst` (cartella `jep-4.3.2.dist-info`) |
| `Invalid thread access` | `reuseForks` rimosso o ignorato | configurazione surefire di `lsh-invivo/pom.xml` |
| `must be unique ... maven-jar-plugin` | Maven 3.9 su un POM non corretto | `mvn -v`; correzione §3.5 |
| `JUnit Version 4.11 is not supported` | build annidata di CROCHET senza `-DskipITs` | goal di `maven-scm-plugin` in `groucho-crochet/pom.xml` |
| Test LSH con risultati inattesi | `bucket.data`/`count.data` rimasti da esecuzioni precedenti | cancellare i file nella directory del modulo |
| Build molto lenta in VirtualBox | VirtualBox su Hyper-V (WSL2 attivo) gira in modalità emulata | usare direttamente WSL2 |
