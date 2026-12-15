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
package it.cnr.iasi.saks.groucho.lab.statecarver;

import org.junit.After;
import org.junit.Assert;
import org.junit.Test;

import it.cnr.iasi.saks.groucho.common.Context;
import it.cnr.iasi.saks.groucho.common.StateCarver;

/**
 * The {@link ParametricStateCarver} is the StateCarver with two setters, for the depth and the final-fields flag:
 * without them it gives the state of the StateCarver, with any depth and flag the state of the
 * ConfigurableStateCarver whose only options are the same depth and flag.
 */
public class ParametricStateCarverTest {

	private static ParametricStateCarver carver(Context context, int depth, boolean finals) {
		ParametricStateCarver carver = new ParametricStateCarver(context);
		carver.setMaxCarvingDepth(depth);
		carver.setProcessFinalFields(finals);
		return carver;
	}

	private static final int MAX_DEPTH = 6;

	/** A final field, an inherited one and a nested array: the parts where the carvers differ. */
	static class Base {
		private int inherited = 1;
	}

	static class Instrumented extends Base {
		private final String fixed = "f";
		private final DummyClass dummy = new DummyClass();
		private final Object[][] grid = { { new DummyClass() } };
		private int counter = 2;
	}

	private static Context context(Object object, int depth) {
		return new Context(object, object.getClass().getName(), "method", "testClass", "test", depth);
	}

	private static Object[] fixtures() {
		DummyClass dummy = new DummyClass();
		DummyGrid grid = new DummyGrid(new DummyCell[][] { { new DummyGround("P"), new DummyWall() },
				{ new DummyGround("o"), new DummyGround() } });
		return new Object[] { dummy, new OtherDummyClass(dummy), new OtherDummyClassPrimitiveTypes(), grid,
				new Instrumented() };
	}

	@After
	public void clearProperties() {
		System.clearProperty(StateCarverOptions.DEPTH_LABEL);
		System.clearProperty(StateCarverOptions.PROCESS_FINAL_FIELDS_LABEL);
	}

	/** Depth of the Context and final fields skipped: the state of the StateCarver, at every depth. */
	@Test
	public void parametersOfTheStateCarverGiveItsState() throws Exception {
		for (Object fixture : fixtures()) {
			for (int depth = 0; depth <= MAX_DEPTH; depth++) {
				Context context = context(fixture, depth);
				Assert.assertEquals(fixture.getClass().getSimpleName() + " at depth " + depth,
						new StateCarver(context).carveAllFields(), new ParametricStateCarver(context).carveAllFields());
			}
		}
	}

	/** Any depth and flag: the state of the ConfigurableStateCarver with only that depth and flag. */
	@Test
	public void sameStateAsTheConfigurableStateCarverWithTheSameParameters() throws Exception {
		for (Object fixture : fixtures()) {
			Context context = context(fixture, 1);
			for (int depth = 1; depth <= MAX_DEPTH; depth++) {
				for (boolean finals : new boolean[] { false, true }) {
					StateCarverOptions options = StateCarverOptions.original().depth(depth).processFinalFields(finals);
					Assert.assertEquals(fixture.getClass().getSimpleName() + " at depth " + depth + ", finals " + finals,
							new ConfigurableStateCarver(context, options).carveAllFields(),
							carver(context, depth, finals).carveAllFields());
				}
			}
		}
	}

	/** The setters change the depth of the Context and add the final fields, not the inherited ones. */
	@Test
	public void depthAndFinalFields() throws Exception {
		Context context = context(new Instrumented(), 1);
		ParametricStateCarver withoutSetters = new ParametricStateCarver(context);

		Assert.assertEquals(1, withoutSetters.getMaxCarvingDepth());
		Assert.assertFalse(withoutSetters.isProcessFinalFields());
		Assert.assertEquals("{counter-->2}", withoutSetters.carveAllFields());
		Assert.assertEquals("{counter-->2%dummy-->[]%fixed-->f%grid-->[]}",
				carver(context, 1, true).carveAllFields());
		Assert.assertEquals("{counter-->2%dummy-->{dummy-->[]%fieldBoolean-->true%fieldChar-->d%fieldInt-->-1"
				+ "%fieldObject-->[]%fieldString-->deafult%otherDummy-->[]}%fixed-->f%grid-->[{}]}",
				carver(context, 2, true).carveAllFields());
	}

	/** The parameters are read from groucho.statecarver.depth and groucho.statecarver.processFinalFields. */
	@Test
	public void fromConfiguration() throws Exception {
		Context context = context(new Instrumented(), 1);
		Assert.assertEquals(new ParametricStateCarver(context).carveAllFields(),
				ParametricStateCarver.fromConfiguration(context).carveAllFields());

		System.setProperty(StateCarverOptions.DEPTH_LABEL, "4");
		System.setProperty(StateCarverOptions.PROCESS_FINAL_FIELDS_LABEL, "true");
		ParametricStateCarver carver = ParametricStateCarver.fromConfiguration(context);

		Assert.assertEquals(4, carver.getMaxCarvingDepth());
		Assert.assertTrue(carver.isProcessFinalFields());
		Assert.assertEquals(carver(context, 4, true).carveAllFields(), carver.carveAllFields());
	}
}
