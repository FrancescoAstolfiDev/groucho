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
package it.cnr.iasi.saks.groucho.gm_history;

import java.io.IOException;

import org.junit.Assert;
import org.junit.BeforeClass;
import org.junit.Test;

import nl.tudelft.jpacman.board.Direction;
import nl.tudelft.jpacman.level.Level;
import nl.tudelft.jpacman.level.Player;

/**
 * Scripted Pacman games under {@link GovernanceManagerByHistory_HASH}, with the state carved by the
 * ParametricStateCarver: the algorithm of the original StateCarver, with the final fields and depth 4 (the
 * depth and the flag of the game configuration, set by the superclass). The hash compares the states exactly,
 * so it shows what the original algorithm can and cannot see.
 * <p>
 * <b>The board is not visible.</b> The StateCarver writes every column of the Square[][] as {@code {}} and does
 * not read the fields of the superclass Unit, where the square of Pac-Man is: a move that does not eat a pellet
 * gives the same state as before, and the manager judges it already known. Only the score changes the state:
 * in a game a state is new exactly when it is the first one or the score has changed
 * ({@link #onlyTheScoreChangesTheStateTest()}).
 * <p>
 * <b>Known limit: the state is not repeatable.</b> The state contains {@code lastUpdate}, the time at which the
 * death animation of Pac-Man was created: two instances of the same level give different states, so replaying a
 * board adds new states and a second instance of the board of the analysis is new
 * ({@link #isCarvedStateRepeatable()}).
 */
public class PacmanBoardsParametricHashHistoryTest_IT extends AbstractPacmanBoardsHistoryTest_IT {

	/** Runs after the setup of the superclass, which restores the previous carver at the end of the suite. */
	@BeforeClass
	public static void chooseParametricStateCarver() {
		System.setProperty(AbstractGovernanceManagerHistory.STATE_CARVER_LABEL,
				AbstractGovernanceManagerHistory.STATE_CARVER_PARAMETRIC);
	}

	@Override
	protected AbstractGovernanceManagerHistory createGovernanceManager() {
		return new GovernanceManagerByHistory_HASH();
	}

	@Override
	protected String expectedStateCarver() {
		return AbstractGovernanceManagerHistory.STATE_CARVER_PARAMETRIC;
	}

	/** Known limit (see the class comment): {@code lastUpdate} changes from one instance of the level to the other. */
	@Override
	protected boolean isCarvedStateRepeatable() {
		return false;
	}

	/**
	 * On every board, the states of a game are judged new exactly when the score changes: the first state, and the
	 * state after each move that eats a pellet. The moves that only change the square of Pac-Man give the state
	 * already stored.
	 */
	@Test
	public void onlyTheScoreChangesTheStateTest() throws IOException {
		for (ScriptedGame game : GAMES) {
			Level level = game.createLevel();
			Player player = game.getPlayer();
			level.start();
			try {
				StringBuilder trace = new StringBuilder();
				StringBuilder expected = new StringBuilder();
				int score = player.getScore();
				this.evaluate(level, trace);
				expected.append('N');
				for (Direction move : game.getMoves()) {
					level.move(player, move);
					this.evaluate(level, trace);
					expected.append(player.getScore() != score ? 'N' : '.');
					score = player.getScore();
				}
				String line = String.format("%-35s board %-9s new when the score changes [%s], manager [%s]",
						"only the score is visible", game.getName(), expected, trace);
				System.out.println("[" + this.getClass().getSimpleName() + "] " + line);
				this.report.append(line).append(System.lineSeparator());
				Assert.assertEquals("Board " + game.getName() + ": a state must be new exactly when the score changes",
						expected.toString(), trace.toString());
			} finally {
				level.stop();
			}
		}
		this.writeReport("onlyTheScoreChangesTheState");
	}
}
