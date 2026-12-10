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
package it.cnr.iasi.saks.groucho.statecarver;

import java.io.File;
import java.io.FileOutputStream;
import java.io.IOException;
import java.io.OutputStreamWriter;
import java.io.Writer;
import java.nio.charset.StandardCharsets;
import java.util.Arrays;
import java.util.List;

import org.junit.Assert;
import org.junit.Test;

import it.cnr.iasi.saks.groucho.common.Context;
import it.cnr.iasi.saks.groucho.common.StateCarverComparison;
import it.cnr.iasi.saks.groucho.common.StateCarverOptions;
import nl.tudelft.jpacman.board.BoardFactory;
import nl.tudelft.jpacman.board.Square;
import nl.tudelft.jpacman.level.Level;
import nl.tudelft.jpacman.level.LevelFactory;
import nl.tudelft.jpacman.level.MapParser;
import nl.tudelft.jpacman.npc.Ghost;
import nl.tudelft.jpacman.npc.ghost.GhostFactory;
import nl.tudelft.jpacman.sprite.PacManSprites;

/**
 * Original StateCarver and ConfigurableStateCarver on JPacman levels that differ in the board or in the ghosts,
 * carved as the in-vivo object of Level.move.
 *
 * The levels are only built, not started: no thread, no window. The report with the states of every level is
 * printed and written to target/state-carver-comparison/pacman-levels.txt.
 */
public class PacmanLevelStateCarverComparisonTest {

	/** Depth needed to reach the squares of the board: Level, Board, Square[][], Square, its occupants. */
	private static final int DEPTH = 3;

	private static final List<String> MAP_A = Arrays.asList("#####", "#P.G#", "#####");
	/** Same size as MAP_A, the pellet replaced by a wall. */
	private static final List<String> MAP_B = Arrays.asList("#####", "#P#G#", "#####");

	/**
	 * The options of demoPacman/testingConfPacmanBasic.properties: all of them, without the executors of the
	 * ghosts (java.util.concurrent), the sprites and the AWT images, which are not the state of the game, and
	 * without the neighbours of every square, which repeat the board.
	 */
	private static StateCarverOptions pacmanOptions() {
		return StateCarverOptions.all().excludePackages("java.util.concurrent", "nl.tudelft.jpacman.sprite", "java.awt")
				.excludeFields("nl.tudelft.jpacman.board.Square.neighbours");
	}

	/** @return a level of the map; every 'G' is the ghost chosen by ghostKind */
	private static Level level(List<String> map, final String ghostKind) {
		PacManSprites sprites = new PacManSprites();
		final GhostFactory ghosts = new GhostFactory(sprites);
		MapParser parser = new MapParser(new LevelFactory(sprites, ghosts), new BoardFactory(sprites)) {
			@Override
			protected void addSquare(Square[][] grid, List<Ghost> ghostList, List<Square> startPositions, int x, int y,
					char c) {
				if (c == 'G') {
					Ghost ghost = "clyde".equals(ghostKind) ? ghosts.createClyde() : ghosts.createBlinky();
					grid[x][y] = this.makeGhostSquare(ghostList, ghost);
				} else {
					super.addSquare(grid, ghostList, startPositions, x, y, c);
				}
			}
		};
		return parser.parseMap(map);
	}

	private static Context context(Level level) {
		return new Context(level, Level.class.getName(), "move", "invivoTestClass", "invivoTestMethod", false, DEPTH);
	}

	@Test
	public void levelsWithDifferentBoardOrGhosts() throws IOException {
		StateCarverComparison a = StateCarverComparison.compare(context(level(MAP_A, "blinky")), pacmanOptions());
		StateCarverComparison aAgain = StateCarverComparison.compare(context(level(MAP_A, "blinky")), pacmanOptions());
		StateCarverComparison otherBoard = StateCarverComparison.compare(context(level(MAP_B, "blinky")), pacmanOptions());
		StateCarverComparison otherGhost = StateCarverComparison.compare(context(level(MAP_A, "clyde")), pacmanOptions());

		String report = "--- level A: map " + MAP_A + ", Blinky" + System.lineSeparator() + a
				+ "--- level A built again" + System.lineSeparator() + aAgain
				+ "--- level B: map " + MAP_B + " (other board), Blinky" + System.lineSeparator() + otherBoard
				+ "--- level C: map " + MAP_A + ", Clyde (other ghost)" + System.lineSeparator() + otherGhost;
		System.out.println(report);
		write(report);

		// the original StateCarver gives the same state for the three levels
		Assert.assertEquals(a.getOriginalState(), otherBoard.getOriginalState());
		Assert.assertEquals(a.getOriginalState(), otherGhost.getOriginalState());

		// the ConfigurableStateCarver tells them apart, and gives the same state for two equal levels
		Assert.assertEquals(a.getConfigurableState(), aAgain.getConfigurableState());
		Assert.assertFalse(a.getConfigurableState().equals(otherBoard.getConfigurableState()));
		Assert.assertFalse(a.getConfigurableState().equals(otherGhost.getConfigurableState()));
		Assert.assertTrue(a.getConfigurableState().contains("Blinky"));
		Assert.assertTrue(otherGhost.getConfigurableState().contains("Clyde"));
	}

	private static void write(String report) throws IOException {
		File directory = new File("target/state-carver-comparison");
		directory.mkdirs();
		Writer out = new OutputStreamWriter(new FileOutputStream(new File(directory, "pacman-levels.txt")),
				StandardCharsets.UTF_8);
		try {
			out.write(report);
		} finally {
			out.close();
		}
	}
}
