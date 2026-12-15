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
package it.cnr.iasi.saks.groucho.lab.statecarver;

/**
 * A small grid of cells, with the shape of the objects that the original StateCarver cannot tell apart: the
 * grid is a final nested array, its cells are subclasses whose state is in the superclass.
 */
public class DummyGrid {

	private final DummyCell[][] cells;
	private int moves;

	/** @param cells the cells of the grid, not copied */
	public DummyGrid(DummyCell[][] cells) {
		this.cells = cells;
		this.moves = 0;
	}

	/** Counts a move. */
	public void move() {
		this.moves++;
	}
}
