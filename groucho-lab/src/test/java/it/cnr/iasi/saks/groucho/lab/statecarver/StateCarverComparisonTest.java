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

import org.junit.Assert;
import org.junit.Test;

import it.cnr.iasi.saks.groucho.common.Context;

/**
 * The ParametricStateCarver and the ConfigurableStateCarver with every option enabled
 * ({@link StateCarverOptions#all()}) on the same inputs, in the style of SimpleCarvingStateTest: for every
 * input, the state expected from each of the two state carvers. The ParametricStateCarver has the same depth
 * and, as all(), the final fields enabled: the two carvers differ only by the options that the original
 * StateCarver does not have.
 * <p>
 * The {@link DummyGrid} inputs have the shape of a game board: a final nested array of cells whose state is
 * declared in their superclass. With the final fields the ParametricStateCarver reaches {@code cells}, but it
 * writes every inner array as {@code {}}: it gives the same state for grids with different cells, and only
 * {@code moves} changes it; the ConfigurableStateCarver tells them apart.
 */
public class StateCarverComparisonTest {

	private static final int DEPTH_DEFAULT = 1;
	/** Grid, the inner array of the cells, the cell: its occupants are read at depth 3. */
	private static final int DEPTH_GRID = 3;

	// ------------------------------------------------------------------ DummyClass

	/** DummyClass has no final field: the state of the StateCarver. */
	private static final String ORACLE_PARAMETRIC_DUMMY_DEPTH_DEFAULT = "{dummy-->[]%fieldBoolean-->true%fieldChar-->d%fieldInt-->-1%fieldObject-->[]%fieldString-->deafult%otherDummy-->[]}";
	private static final String ORACLE_CONFIGURABLE_DUMMY_DEPTH_DEFAULT = "DummyClass{dummy-->OtherDummyClass%fieldBoolean-->true%fieldChar-->d%fieldInt-->-1%fieldObject-->Object%fieldString-->deafult%otherDummy-->OtherDummyClassPrimitiveTypes}";

	private static final String ORACLE_PARAMETRIC_DUMMY_DEPTH_2 = "{dummy-->{dc-->[]%myList-->[]%mySimpleState-->999%v-->[]%words-->[]}%fieldBoolean-->true%fieldChar-->d%fieldInt-->-1%fieldObject-->{}%fieldString-->deafult%otherDummy-->{fieldBooleanOther-->false%fieldCharOther-->c%fieldEnum-->three%fieldIntOther-->88%fieldStringOther-->thisIsFoo}}";
	private static final String ORACLE_CONFIGURABLE_DUMMY_DEPTH_2 = "DummyClass{dummy-->OtherDummyClass{dc-->DummyClass%myList-->ArrayList[OtherDummyClassPrimitiveTypesçOtherDummyClassPrimitiveTypesçOtherDummyClassPrimitiveTypesçOtherDummyClassPrimitiveTypesçOtherDummyClassPrimitiveTypes]%mySimpleState-->999%v-->Vector[10ç20ç30ç40ç50]%words-->Vector[FooçBoo]}%fieldBoolean-->true%fieldChar-->d%fieldInt-->-1%fieldObject-->Object{}%fieldString-->deafult%otherDummy-->OtherDummyClassPrimitiveTypes{fieldBooleanOther-->false%fieldCharOther-->c%fieldEnum-->three%fieldIntOther-->88%fieldStringOther-->thisIsFoo}}";

	// ------------------------------------------------------------------ DummyGrid

	/** The same for every grid that was never moved: the inner array of the cells is written as {}. */
	private static final String ORACLE_PARAMETRIC_GRID = "{cells-->[{}]%moves-->0}";
	private static final String ORACLE_PARAMETRIC_GRID_MOVED = "{cells-->[{}]%moves-->1}";

	/** Input: a cell with "P", a cell with "o". */
	private static final String ORACLE_CONFIGURABLE_GRID_OCCUPIED = "DummyGrid{cells-->[[DummyGround{occupants-->ArrayList[P]}çDummyGround{occupants-->ArrayList[o]}]]%moves-->0}";
	/** Input: a cell with "P", a wall. */
	private static final String ORACLE_CONFIGURABLE_GRID_WALL = "DummyGrid{cells-->[[DummyGround{occupants-->ArrayList[P]}çDummyWall{}]]%moves-->0}";
	/** Input: a cell with "P", an empty cell (its empty list is not written). */
	private static final String ORACLE_CONFIGURABLE_GRID_EMPTY = "DummyGrid{cells-->[[DummyGround{occupants-->ArrayList[P]}çDummyGround{}]]%moves-->0}";
	/** Input: the occupied grid after one move. */
	private static final String ORACLE_CONFIGURABLE_GRID_MOVED = "DummyGrid{cells-->[[DummyGround{occupants-->ArrayList[P]}çDummyGround{occupants-->ArrayList[o]}]]%moves-->1}";

	// ------------------------------------------------------------------ utilities

	private static DummyGrid grid(DummyCell second) {
		return new DummyGrid(new DummyCell[][] { { new DummyGround("P"), second } });
	}

	private static Context context(Object object, int depth) {
		return new Context(object, object.getClass().getCanonicalName(), "dummyMethodUnderInvivoSession",
				"dummyInvivoTestClass", "dummyInvivoTest", depth);
	}

	/** The ParametricStateCarver with the depth of the Context and, as {@link StateCarverOptions#all()}, the final fields. */
	private static String carveParametric(Object object, int depth) throws ClassNotFoundException {
		ParametricStateCarver carver = new ParametricStateCarver(context(object, depth));
		carver.setProcessFinalFields(true);
		String carvedState = carver.carveAllFields();
		System.out.println("Carved State (ParametricStateCarver): " + carvedState);
		return carvedState;
	}

	private static String carveConfigurable(Object object, int depth) {
		String carvedState = new ConfigurableStateCarver(context(object, depth), StateCarverOptions.all())
				.carveAllFields();
		System.out.println("Carved State (ConfigurableStateCarver): " + carvedState);
		return carvedState;
	}

	// ------------------------------------------------------------------ tests

	@Test
	public void dummyClassTest() throws ClassNotFoundException {
		DummyClass input = new DummyClass();

		Assert.assertEquals(ORACLE_PARAMETRIC_DUMMY_DEPTH_DEFAULT, carveParametric(input, DEPTH_DEFAULT));
		Assert.assertEquals(ORACLE_CONFIGURABLE_DUMMY_DEPTH_DEFAULT, carveConfigurable(input, DEPTH_DEFAULT));
	}

	@Test
	public void deeperDummyClassTest() throws ClassNotFoundException {
		DummyClass input = new DummyClass();

		Assert.assertEquals(ORACLE_PARAMETRIC_DUMMY_DEPTH_2, carveParametric(input, 2));
		Assert.assertEquals(ORACLE_CONFIGURABLE_DUMMY_DEPTH_2, carveConfigurable(input, 2));
	}

	@Test
	public void gridWithOccupiedCellsTest() throws ClassNotFoundException {
		DummyGrid input = grid(new DummyGround("o"));

		Assert.assertEquals(ORACLE_PARAMETRIC_GRID, carveParametric(input, DEPTH_GRID));
		Assert.assertEquals(ORACLE_CONFIGURABLE_GRID_OCCUPIED, carveConfigurable(input, DEPTH_GRID));
	}

	@Test
	public void gridWithWallTest() throws ClassNotFoundException {
		DummyGrid input = grid(new DummyWall());

		Assert.assertEquals(ORACLE_PARAMETRIC_GRID, carveParametric(input, DEPTH_GRID));
		Assert.assertEquals(ORACLE_CONFIGURABLE_GRID_WALL, carveConfigurable(input, DEPTH_GRID));
	}

	@Test
	public void gridWithEmptyCellTest() throws ClassNotFoundException {
		DummyGrid input = grid(new DummyGround());

		Assert.assertEquals(ORACLE_PARAMETRIC_GRID, carveParametric(input, DEPTH_GRID));
		Assert.assertEquals(ORACLE_CONFIGURABLE_GRID_EMPTY, carveConfigurable(input, DEPTH_GRID));
	}

	@Test
	public void gridAfterAMoveTest() throws ClassNotFoundException {
		DummyGrid input = grid(new DummyGround("o"));
		input.move();

		Assert.assertEquals(ORACLE_PARAMETRIC_GRID_MOVED, carveParametric(input, DEPTH_GRID));
		Assert.assertEquals(ORACLE_CONFIGURABLE_GRID_MOVED, carveConfigurable(input, DEPTH_GRID));
	}
}
