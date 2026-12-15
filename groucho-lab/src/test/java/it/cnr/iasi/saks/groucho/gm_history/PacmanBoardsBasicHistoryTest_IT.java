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

/**
 * Scripted Pacman games on distinct boards under {@link GovernanceManagerBasic}.
 * <p>
 * <b>Known limit.</b> The manager sends the carved state to the server, which compares it by similarity
 * (LSH on the set of the 5-character shingles of the string, threshold about 0.87, see
 * lsh-invivo/py/lshinvivo.py). The states of a Level are almost only repetitions of the same squares
 * ({@code BoardFactory$Wall{}}, {@code Ground{occupants-->ArrayList[Pellet]}}): boards with a different shape
 * give almost the same set of shingles, because the set loses the position of the squares. After the first
 * board ("corridor") the others ("room", "cross") are judged already known and add no state. Replaying the
 * same board still adds no state, as expected. GovernanceManagerByHistory_HASH, whose server compares a
 * 64-bit hash of the state, does not have this limit.
 * <p>
 * The same holds for the board of the analysis (#P.. .G#): the carved strings of B1 (one pellet less), B2 (a
 * wall in place of the floor) and B0 after a move are all different from B0, but their sets of shingles are
 * almost the same (Jaccard similarity with B0: 1.000, 0.994 and 0.952). For B1 the set is identical: a pellet
 * less removes one repetition of {@code Ground{occupants-->ArrayList[Pellet]}}, and the other pellets keep the
 * same shingles. The server judges all three already known.
 */
public class PacmanBoardsBasicHistoryTest_IT extends AbstractPacmanBoardsHistoryTest_IT {

	/** The only board whose first game adds new states: the first one played, on an empty history. */
	private static final String FIRST_BOARD = "corridor";

	/** @return a new {@link GovernanceManagerBasic}, the manager verified by this suite */
	@Override
	protected AbstractGovernanceManagerHistory createGovernanceManager() {
		return new GovernanceManagerBasic();
	}

	/** Known limit (see the class comment): the variants of the board of the analysis are judged known. */
	@Override
	protected boolean isExpectedToDistinguishAnalysisVariants() {
		return false;
	}

	/** Known limit (see the class comment): only the first board adds new states. */
	@Override
	protected boolean isExpectedToAddNewStates(String boardName) {
		return FIRST_BOARD.equals(boardName);
	}
}
