/*
 * This file is part of the GROUCHO project.
 *
 * GROUCHO is free software: you can redistribute it and/or modify
 * it under the terms of the GNU Lesser General Public License as published by
 * the Free Software Foundation, either version 3 of the License, or
 * (at your option) any later version.
 *
 * GROUCHO is distributed in the hope that it will be useful,
 * but WITHOUT ANY WARRANTY; without even the implied warranty of
 * MERCHANTABILITY or FITNESS FOR A PARTICULAR PURPOSE.  See the
 * GNU Lesser General Public License for more details.
 *
 * You should have received a copy of the GNU Lesser General Public License
 * along with GROUCHO.  If not, see <https://www.gnu.org/licenses/>
 *
 */
package it.cnr.iasi.saks.groucho.gm_history;

import java.io.File;
import java.io.FileOutputStream;
import java.io.IOException;
import java.io.OutputStreamWriter;
import java.io.Writer;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.Collections;
import java.util.HashMap;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

import org.junit.AfterClass;
import org.junit.Assert;
import org.junit.Before;
import org.junit.BeforeClass;
import org.junit.Test;

import it.cnr.iasi.saks.groucho.common.Context;
import it.cnr.iasi.saks.groucho.lab.statecarver.StateCarverOptions;
import it.cnr.iasi.saks.groucho.lsh.exceptions.LSHException;
import it.cnr.iasi.saks.groucho.lsh.rest_client.StateObserverRestClientFactory;
import nl.tudelft.jpacman.board.BoardFactory;
import nl.tudelft.jpacman.board.Direction;
import nl.tudelft.jpacman.level.Level;
import nl.tudelft.jpacman.level.LevelFactory;
import nl.tudelft.jpacman.level.MapParser;
import nl.tudelft.jpacman.level.Player;
import nl.tudelft.jpacman.level.PlayerFactory;
import nl.tudelft.jpacman.npc.ghost.GhostFactory;
import nl.tudelft.jpacman.sprite.PacManSprites;

/**
 * Plays scripted JPacman games (a board and a finite sequence of moves) under a history-based
 * Governance Manager, and checks what the manager stores in the groucho-lsh-rest history:
 * <ul>
 * <li>the first game on each distinct board adds new states to the history;</li>
 * <li>replaying the same board with the same moves adds no new state.</li>
 * </ul>
 * The game reproduces, without the GROUCHO agents, what happens in-vivo at every {@code Level.move}:
 * the state of the {@link Level} is carved and evaluated by the manager; when it is new the in-vivo
 * session runs and, at its end, the manager marks the state on the server. A "new state" is therefore
 * an activation of the session.
 * <p>
 * The boards have no ghosts on purpose: the ghosts are moved by timer threads, so their moves (and the
 * carved states) would change from one run to the other. With Pac-Man only the game is deterministic.
 * <p>
 * The history is reset on the test server (port 8081, started by
 * {@link AbstractGovernanceManagerHistoryTest_IT}) before every test, so each test starts from an
 * empty history. A report of the games is written in {@code target/pacman-boards-history/}.
 */
public abstract class AbstractPacmanBoardsHistoryTest_IT {

	/** The carver options of demoPacman/testingConfPacmanGame.properties, given as -D (they win over the file). */
	private static final Map<String, String> CARVER_PROPERTIES = new LinkedHashMap<String, String>();
	static {
		CARVER_PROPERTIES.put(AbstractGovernanceManagerHistory.STATE_CARVER_LABEL,
				AbstractGovernanceManagerHistory.STATE_CARVER_CONFIGURABLE);
		CARVER_PROPERTIES.put(StateCarverOptions.DEPTH_LABEL, "4");
		CARVER_PROPERTIES.put(StateCarverOptions.PROCESS_FINAL_FIELDS_LABEL, "true");
		CARVER_PROPERTIES.put(StateCarverOptions.SKIP_STATIC_FIELDS_LABEL, "true");
		CARVER_PROPERTIES.put(StateCarverOptions.PROCESS_SUPERCLASS_FIELDS_LABEL, "true");
		CARVER_PROPERTIES.put(StateCarverOptions.SKIP_INSTRUMENTATION_FIELDS_LABEL, "true");
		CARVER_PROPERTIES.put(StateCarverOptions.WRITE_CLASS_NAMES_LABEL, "true");
		CARVER_PROPERTIES.put(StateCarverOptions.EXPAND_NESTED_ARRAYS_LABEL, "true");
		CARVER_PROPERTIES.put(StateCarverOptions.COLLECTIONS_BY_CONTENT_LABEL, "true");
		CARVER_PROPERTIES.put(StateCarverOptions.SKIP_EMPTY_CONTAINERS_LABEL, "true");
		CARVER_PROPERTIES.put(StateCarverOptions.DETECT_CYCLES_LABEL, "true");
		CARVER_PROPERTIES.put(StateCarverOptions.EXCLUDED_PACKAGES_LABEL,
				"java.util.concurrent,nl.tudelft.jpacman.sprite,java.awt");
		CARVER_PROPERTIES.put(StateCarverOptions.EXCLUDED_FIELDS_LABEL, "nl.tudelft.jpacman.board.Square.neighbours");
	}

	/** Values of the carver properties before this suite, restored at the end. */
	private static final Map<String, String> PREVIOUS_PROPERTIES = new HashMap<String, String>();

	private static final String REPORT_DIRECTORY = "target/pacman-boards-history";

	private static final Direction N = Direction.NORTH;
	private static final Direction S = Direction.SOUTH;
	private static final Direction E = Direction.EAST;
	private static final Direction W = Direction.WEST;

	/** The scripted games: distinct boards, each with its own finite sequence of moves. */
	protected static final List<ScriptedGame> GAMES = Collections.unmodifiableList(Arrays.asList(
			new ScriptedGame("corridor", Arrays.asList(
					"#########",
					"#P......#",
					"#.#####.#",
					"#.......#",
					"#########"),
					Arrays.asList(E, E, E, E, E, E, S, S, W, W, W)),
			new ScriptedGame("room", Arrays.asList(
					"#######",
					"#.   .#",
					"# ### #",
					"#P   .#",
					"#######"),
					Arrays.asList(N, N, E, E, E, E, S, S, W)),
			new ScriptedGame("cross", Arrays.asList(
					"###########",
					"#....#....#",
					"#.##.#.##.#",
					"#....P....#",
					"#.##.#.##.#",
					"#....#....#",
					"###########"),
					Arrays.asList(W, W, W, W, N, N, E, E, E, S, S, E, E, E, E, E, E))));

	/**
	 * The board of the analysis of the state carvers (documentation/StateCarverAnalysis.docx, section 5): a
	 * corridor with Pac-Man, three pellets, an empty floor and a ghost. B0 is the reference board.
	 */
	protected static final List<String> ANALYSIS_BOARD_B0 = Arrays.asList("########", "#P.. .G#", "########");

	/** B1: B0 without the first pellet. */
	protected static final List<String> ANALYSIS_BOARD_B1 = Arrays.asList("########", "#P . .G#", "########");

	/** B2: B0 with a wall in place of the empty floor. */
	protected static final List<String> ANALYSIS_BOARD_B2 = Arrays.asList("########", "#P..#.G#", "########");

	protected AbstractGovernanceManagerHistory gm;

	protected final StringBuilder report = new StringBuilder();

	/** @return a new instance of the Governance Manager verified by the subclass */
	protected abstract AbstractGovernanceManagerHistory createGovernanceManager();

	/**
	 * @return the state carver that the manager must use: by default the ConfigurableStateCarver, with the options of
	 *         the game; a subclass that chooses another carver overrides this method
	 */
	protected String expectedStateCarver() {
		return AbstractGovernanceManagerHistory.STATE_CARVER_CONFIGURABLE;
	}

	@BeforeClass
	public static void setUpCarverAndServer() throws IOException, InterruptedException {
		for (Map.Entry<String, String> property : CARVER_PROPERTIES.entrySet()) {
			PREVIOUS_PROPERTIES.put(property.getKey(), System.getProperty(property.getKey()));
			System.setProperty(property.getKey(), property.getValue());
		}
		AbstractGovernanceManagerHistoryTest_IT.setUpTestServer();
	}

	@AfterClass
	public static void tearDownCarverAndServer() throws InterruptedException {
		AbstractGovernanceManagerHistoryTest_IT.tearDownTestServer();
		for (Map.Entry<String, String> property : PREVIOUS_PROPERTIES.entrySet()) {
			if (property.getValue() == null) {
				System.clearProperty(property.getKey());
			} else {
				System.setProperty(property.getKey(), property.getValue());
			}
		}
		PREVIOUS_PROPERTIES.clear();
	}

	/**
	 * Empties the history on the test server: the counts of new states are meaningful only from a known
	 * history. The reset clears both the plain and the LSH history of the server.
	 */
	@Before
	public void resetHistory() throws LSHException {
		new StateObserverRestClientFactory(AbstractGovernanceManagerHistoryTest_IT.testServerUrlBasePath())
				.getStateObserver().resetStateObserver();
		GMHistoryDummyInvivoTest.resetInvocations();
		this.gm = this.createGovernanceManager();
		Assert.assertEquals("The state carver of the Pacman states", this.expectedStateCarver(), this.gm.getStateCarver());
	}

	// -------------------------------------------------------------------- test

	/**
	 * Whether the first game on the board, played after the boards that precede it in {@link #GAMES}, adds
	 * new states to the history. By default every distinct board does; a subclass overrides this method to
	 * record a known limit of its manager.
	 *
	 * @param boardName the name of the board
	 * @return true if its first game must add new states, false if it must add none
	 */
	protected boolean isExpectedToAddNewStates(String boardName) {
		return true;
	}

	/**
	 * The first game on each distinct board adds at least one state to the history, unless the manager
	 * declares, with {@link #isExpectedToAddNewStates(String)}, that it judges the board already known.
	 */
	@Test
	public void eachDistinctBoardAddsNewStatesTest() throws IOException {
		Map<String, Integer> newStates = this.playAll("first game on each board");
		this.writeReport("eachDistinctBoardAddsNewStates");

		for (ScriptedGame game : GAMES) {
			int count = newStates.get(game.getName()).intValue();
			if (this.isExpectedToAddNewStates(game.getName())) {
				Assert.assertTrue("Board " + game.getName() + ": its first game must add new states to the history",
						count > 0);
			} else {
				Assert.assertEquals("Board " + game.getName() + ": known limit, the manager judges it already known;"
						+ " if it now adds new states the limit is gone and the expectation must be updated", 0, count);
			}
		}
	}

	/** Replaying every board with the same moves adds no state: they were all stored by the first games. */
	@Test
	public void replayingSameBoardsAndMovesAddsNoNewStatesTest() throws IOException {
		Map<String, Integer> firstNewStates = this.playAll("first game on each board");
		Map<String, Integer> replayNewStates = this.playAll("replay: same boards, same moves");
		this.writeReport("replayingSameBoardsAndMovesAddsNoNewStates");

		int firstTotal = 0;
		for (int count : firstNewStates.values()) {
			firstTotal += count;
		}
		Assert.assertTrue("The first games must have filled the history", firstTotal > 0);
		for (ScriptedGame game : GAMES) {
			this.assertReplay(game, replayNewStates.get(game.getName()).intValue());
		}
	}

	/** Replaying a board right after its first game adds no state, before any other board is played. */
	@Test
	public void replayingABoardRightAfterItsGameAddsNoNewStatesTest() throws IOException {
		for (ScriptedGame game : GAMES) {
			this.play(game, "first game");
			int replayNewStates = this.play(game, "replay");
			this.assertReplay(game, replayNewStates);
		}
		this.writeReport("replayingABoardRightAfterItsGameAddsNoNewStates");
	}

	/** A replay adds no state, or, for a carver that is not repeatable, the first state of the replay is new. */
	private void assertReplay(ScriptedGame game, int replayNewStates) {
		if (this.isCarvedStateRepeatable()) {
			Assert.assertEquals("Board " + game.getName() + ": the replay must not add new states", 0, replayNewStates);
		} else {
			Assert.assertTrue("Board " + game.getName() + ": known limit, a new instance of the level gives a new state;"
					+ " if the replay now adds none the limit is gone and the expectation must be updated",
					replayNewStates > 0);
		}
	}

	/**
	 * Whether the manager tells apart the variants of the board of the analysis (B1, B2, B0 after a move) from
	 * B0. By default it does; a subclass overrides this method to record a known limit of its manager.
	 *
	 * @return true if the variants must be new states, false if they must be judged already known
	 */
	protected boolean isExpectedToDistinguishAnalysisVariants() {
		return true;
	}

	/**
	 * Whether two instances of the same level, with the same moves, give the same carved state. By default they
	 * do, and replaying a board adds no state; a subclass overrides this method to record a carver whose state
	 * changes from one instance to the other.
	 *
	 * @return true if the same board and moves must be the same states, false if they must be new states again
	 */
	protected boolean isCarvedStateRepeatable() {
		return true;
	}

	/**
	 * The variants of the board of the analysis are distinct states for the manager, and the same board is the
	 * same state. On an empty history:
	 * <ol>
	 * <li>B0 is new;</li>
	 * <li>B1 (one pellet less), B2 (a wall in place of the floor) and B0 after a move of Pac-Man to the east,
	 * which eats the first pellet, are new as well: they differ from B0 and from each other;</li>
	 * <li>a second instance of B0 is already known.</li>
	 * </ol>
	 * They are the criteria C2, C3, C4 and C1 of the analysis, evaluated by the manager and its server instead
	 * of by comparing the strings. A manager that declares, with
	 * {@link #isExpectedToDistinguishAnalysisVariants()}, that it cannot tell them apart must judge B1, B2 and
	 * B0+move already known.
	 */
	@Test
	public void analysisBoardVariantsAreDistinctStatesTest() throws IOException {
		Map<String, Level> variants = new LinkedHashMap<String, Level>();
		variants.put("B0", frozenLevel(ANALYSIS_BOARD_B0));
		variants.put("B1", frozenLevel(ANALYSIS_BOARD_B1));
		variants.put("B2", frozenLevel(ANALYSIS_BOARD_B2));
		variants.put("B0+move", frozenLevel(ANALYSIS_BOARD_B0, E));

		StringBuilder trace = new StringBuilder();
		Map<String, Boolean> isNew = new LinkedHashMap<String, Boolean>();
		for (Map.Entry<String, Level> variant : variants.entrySet()) {
			isNew.put(variant.getKey(), this.evaluate(variant.getValue(), trace) == 1);
		}
		boolean secondB0IsNew = this.evaluate(frozenLevel(ANALYSIS_BOARD_B0), trace) == 1;

		String line = String.format("%-35s B0, B1, B2, B0+move, B0 again  [%s]", "analysis board variants", trace);
		System.out.println("[" + this.getClass().getSimpleName() + "] " + line);
		this.report.append(line).append(System.lineSeparator());
		this.writeReport("analysisBoardVariantsAreDistinctStates");

		Assert.assertTrue("Board B0 of the analysis: on an empty history it must be a new state", isNew.get("B0"));
		for (Map.Entry<String, Boolean> variant : isNew.entrySet()) {
			if ("B0".equals(variant.getKey())) {
				continue;
			}
			if (this.isExpectedToDistinguishAnalysisVariants()) {
				Assert.assertTrue("Board " + variant.getKey() + " of the analysis: it must be a new state",
						variant.getValue());
			} else {
				Assert.assertFalse("Board " + variant.getKey() + " of the analysis: known limit, the manager judges it"
						+ " already known; if it is now new the limit is gone and the expectation must be updated",
						variant.getValue());
			}
		}
		if (this.isCarvedStateRepeatable()) {
			Assert.assertFalse("A second instance of B0 must be the state already stored", secondB0IsNew);
		} else {
			Assert.assertTrue("Known limit: a second instance of B0 gives a new state", secondB0IsNew);
		}
	}

	/**
	 * Builds a level of the map, starts it, applies the moves to Pac-Man and stops it. The level is stopped
	 * before the ghosts move for the first time (half of their interval, more than 100 ms, after the start):
	 * the carved state is then the same at every run.
	 */
	private static Level frozenLevel(List<String> map, Direction... moves) {
		ScriptedGame game = new ScriptedGame("analysis", map, Arrays.asList(moves));
		Level level = game.createLevel();
		level.start();
		try {
			for (Direction move : moves) {
				level.move(game.getPlayer(), move);
			}
		} finally {
			level.stop();
		}
		return level;
	}

	// ------------------------------------------------------------------- games

	/** Plays every game once, in order. @return the new states of each board, by board name */
	private Map<String, Integer> playAll(String round) {
		Map<String, Integer> newStates = new LinkedHashMap<String, Integer>();
		for (ScriptedGame game : GAMES) {
			newStates.put(game.getName(), this.play(game, round));
		}
		return newStates;
	}

	/**
	 * Plays the game: the state of the level is evaluated before the first move and after every move.
	 * When the manager judges it new, the in-vivo session runs and marks it, as in-vivo.
	 *
	 * @return the number of new states, that is of in-vivo sessions
	 */
	private int play(ScriptedGame game, String round) {
		Level level = game.createLevel();
		Player player = game.getPlayer();
		level.start();
		try {
			StringBuilder trace = new StringBuilder();
			int newStates = this.evaluate(level, trace);
			for (Direction move : game.getMoves()) {
				level.move(player, move);
				newStates += this.evaluate(level, trace);
			}
			String line = String.format("%-35s board %-9s moves %2d  evaluations %2d  new states %2d  [%s]", round,
					game.getName(), game.getMoves().size(), game.getMoves().size() + 1, newStates, trace);
			System.out.println("[" + this.getClass().getSimpleName() + "] " + line);
			this.report.append(line).append(System.lineSeparator());
			return newStates;
		} finally {
			level.stop();
		}
	}

	/** @return 1 if the state is new (and so the session ran and marked it), 0 otherwise */
	protected int evaluate(Level level, StringBuilder trace) {
		Context context = new Context(level, Level.class.getName(), "move", GMHistoryDummyInvivoTest.class.getName(),
				GMHistoryDummyInvivoTest.INVIVO_TEST_METHOD);
		boolean isNew = this.gm.evaluateActivation(context);
		if (isNew) {
			this.gm.doInvivoTestingSession(context);
		}
		trace.append(isNew ? 'N' : '.');
		return isNew ? 1 : 0;
	}

	protected void writeReport(String testName) throws IOException {
		File directory = new File(REPORT_DIRECTORY);
		directory.mkdirs();
		File file = new File(directory, this.getClass().getSimpleName() + "-" + testName + ".txt");
		Writer out = new OutputStreamWriter(new FileOutputStream(file), StandardCharsets.UTF_8);
		try {
			out.write("N = new state (session run and state marked), . = known state" + System.lineSeparator());
			out.write(this.report.toString());
		} finally {
			out.close();
		}
	}

	/** A board of JPacman and the finite sequence of moves applied to Pac-Man on it. */
	protected static final class ScriptedGame {

		private final String name;
		private final List<String> map;
		private final List<Direction> moves;
		private Player player;

		ScriptedGame(String name, List<String> map, List<Direction> moves) {
			this.name = name;
			this.map = Collections.unmodifiableList(new ArrayList<String>(map));
			this.moves = Collections.unmodifiableList(new ArrayList<Direction>(moves));
		}

		/** @return a new level of the board, with a new Pac-Man registered on its start square */
		Level createLevel() {
			PacManSprites sprites = new PacManSprites();
			MapParser parser = new MapParser(new LevelFactory(sprites, new GhostFactory(sprites)),
					new BoardFactory(sprites));
			Level level = parser.parseMap(this.map);
			this.player = new PlayerFactory(sprites).createPacMan();
			level.registerPlayer(this.player);
			return level;
		}

		/** @return the Pac-Man of the last level created */
		Player getPlayer() {
			return this.player;
		}

		String getName() {
			return this.name;
		}

		List<Direction> getMoves() {
			return this.moves;
		}
	}
}
