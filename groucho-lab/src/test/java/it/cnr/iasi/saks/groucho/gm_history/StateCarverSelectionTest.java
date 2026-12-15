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

import org.junit.After;
import org.junit.Assert;
import org.junit.Test;

import it.cnr.iasi.saks.groucho.lab.statecarver.ConfigurableStateCarver;
import it.cnr.iasi.saks.groucho.lab.statecarver.ParametricStateCarver;
import it.cnr.iasi.saks.groucho.common.Context;
import it.cnr.iasi.saks.groucho.common.StateCarver;
import it.cnr.iasi.saks.groucho.lab.statecarver.StateCarverOptions;

/**
 * The history-based Governance Managers carve the state with the carver chosen by
 * groucho.lab.governance.stateCarver. No server is needed: only carveState is called.
 */
public class StateCarverSelectionTest {

	/** A final field and an inherited one: the two carvers give different states. */
	static class Base {
		private int inherited = 1;
	}

	static class Instrumented extends Base {
		private final String fixed = "f";
		private int counter = 2;
	}

	private static Context context() {
		Instrumented object = new Instrumented();
		return new Context(object, Instrumented.class.getName(), "method", "testClass", "test");
	}

	@After
	public void clearProperties() {
		System.clearProperty(AbstractGovernanceManagerHistory.STATE_CARVER_LABEL);
		System.clearProperty(StateCarverOptions.PROCESS_FINAL_FIELDS_LABEL);
		System.clearProperty(StateCarverOptions.PROCESS_SUPERCLASS_FIELDS_LABEL);
		System.clearProperty(StateCarverOptions.DEPTH_LABEL);
	}

	@Test
	public void originalStateCarverByDefault() throws Exception {
		GovernanceManagerBasic gm = new GovernanceManagerBasic();
		Context context = context();

		Assert.assertFalse(gm.isConfigurableStateCarver());
		Assert.assertEquals(new StateCarver(context).carveAllFields(), gm.carveState(context));
		Assert.assertEquals("{counter-->2}", gm.carveState(context));
	}

	@Test
	public void configurableStateCarver() throws Exception {
		System.setProperty(AbstractGovernanceManagerHistory.STATE_CARVER_LABEL, "configurable");
		System.setProperty(StateCarverOptions.PROCESS_FINAL_FIELDS_LABEL, "true");
		System.setProperty(StateCarverOptions.PROCESS_SUPERCLASS_FIELDS_LABEL, "true");
		GovernanceManagerBasic gm = new GovernanceManagerBasic();
		Context context = context();

		Assert.assertTrue(gm.isConfigurableStateCarver());
		Assert.assertEquals(new ConfigurableStateCarver(context, StateCarverOptions.fromConfiguration()).carveAllFields(),
				gm.carveState(context));
		Assert.assertEquals("{counter-->2%fixed-->f%inherited-->1}", gm.carveState(context));
	}

	/** The original algorithm with the final fields: the inherited field is still skipped, as in the StateCarver. */
	@Test
	public void parametricStateCarver() throws Exception {
		System.setProperty(AbstractGovernanceManagerHistory.STATE_CARVER_LABEL, "parametric");
		System.setProperty(StateCarverOptions.PROCESS_FINAL_FIELDS_LABEL, "true");
		System.setProperty(StateCarverOptions.PROCESS_SUPERCLASS_FIELDS_LABEL, "true");
		System.setProperty(StateCarverOptions.DEPTH_LABEL, "4");
		GovernanceManagerBasic gm = new GovernanceManagerBasic();
		Context context = context();

		Assert.assertFalse(gm.isConfigurableStateCarver());
		Assert.assertEquals(AbstractGovernanceManagerHistory.STATE_CARVER_PARAMETRIC, gm.getStateCarver());
		ParametricStateCarver carver = new ParametricStateCarver(context);
		carver.setMaxCarvingDepth(4);
		carver.setProcessFinalFields(true);
		Assert.assertEquals(carver.carveAllFields(), gm.carveState(context));
		Assert.assertEquals("{counter-->2%fixed-->f}", gm.carveState(context));
	}

	/** The queued manager inherits the choice, in probability mode too (no server). */
	@Test
	public void queuedManagerToo() throws Exception {
		System.setProperty(AbstractGovernanceManagerHistory.STATE_CARVER_LABEL, "configurable");
		System.setProperty(StateCarverOptions.PROCESS_FINAL_FIELDS_LABEL, "true");
		GovernanceManagerQueuedByHistory gm = new GovernanceManagerQueuedByHistory(1.0f, 1, 42L, false);

		Assert.assertEquals("{counter-->2%fixed-->f}", gm.carveState(context()));
	}

	@Test(expected = IllegalArgumentException.class)
	public void unknownStateCarver() {
		System.setProperty(AbstractGovernanceManagerHistory.STATE_CARVER_LABEL, "other");
		new GovernanceManagerBasic();
	}
}
