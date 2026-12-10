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

import java.util.Random;

import nl.tudelft.jpacman.Launcher;
import nl.tudelft.jpacman.board.Direction;
import nl.tudelft.jpacman.game.Game;
import nl.tudelft.jpacman.level.Player;

/**
 * Plays a JPacman game without the keyboard: it opens the window, starts the game and moves Pac-Man in random
 * directions drawn from a fixed seed, one move every interval, until the moves are over or the game ends. Then
 * it closes the JVM, as the window of JPacman does (the shutdown hook of PacmanOriginalSuiteInvivoTestClass
 * writes the summary of the sessions).
 *
 * It replaces the main class of the pacmanGameProfile:
 *   mvn -PpacmanGameProfile verify -pl groucho-lab -Dpacman.game.mainClass=it.cnr.iasi.saks.groucho.demoPacman.PacmanAutoPlayer
 *
 * System properties (pass them in pacman.game.jvmDebug, the free argument of the game JVM):
 * pacman.autoplay.seed (default 42), pacman.autoplay.moves (default 200), pacman.autoplay.intervalMs (default 150).
 *
 * The moves of Pac-Man repeat with the same seed; the ghosts move on their own threads and some of them at random,
 * so the game as a whole does not repeat exactly. No other thread is started here: the threads of the game are
 * the ones GROUCHO has to pause during a session.
 */
public final class PacmanAutoPlayer {

	private PacmanAutoPlayer() {
	}

	public static void main(String[] args) throws InterruptedException {
		long seed = Long.getLong("pacman.autoplay.seed", 42L);
		int moves = Integer.getInteger("pacman.autoplay.moves", 200);
		long intervalMs = Long.getLong("pacman.autoplay.intervalMs", 150L);

		Launcher launcher = new Launcher();
		launcher.launch();
		Game game = launcher.getGame();
		game.start();
		Player player = game.getPlayers().get(0);

		Random random = new Random(seed);
		Direction[] directions = Direction.values();
		long start = System.currentTimeMillis();
		int done = 0;
		while ((done < moves) && game.isInProgress()) {
			game.move(player, directions[random.nextInt(directions.length)]);
			done++;
			Thread.sleep(intervalMs);
		}
		System.out.println("[PacmanAutoPlayer] seed=" + seed + " moves=" + done + "/" + moves + " in "
				+ (System.currentTimeMillis() - start) + " ms, game in progress=" + game.isInProgress()
				+ ", player alive=" + player.isAlive() + ", score=" + player.getScore());
		System.exit(0);
	}
}
