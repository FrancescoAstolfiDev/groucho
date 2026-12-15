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

import org.junit.Assert;
import org.junit.Test;

import it.cnr.iasi.saks.groucho.common.Context;

/**
 * The tests of {@code SimpleCarvingStateTest} (groucho-core, package carvingStateTests), written once
 * for any state carver: a subclass only says how a {@link Context} is carved.
 * <p>
 * The oracles are those of SimpleCarvingStateTest, on the copies of its dummy classes in this package
 * (groucho-lab cannot see the tests of groucho-core). A subclass whose carver is configured to give a
 * different state overrides the oracle methods.
 */
public abstract class AbstractCarvingStateTest {

	/** Oracle of SimpleCarvingStateTest at the default depth of the Context (1), fields sorted by name. */
	public static final String ORACLE_DEPTH_DEFAULT = "{dummy-->[]%fieldBoolean-->true%fieldChar-->d%fieldInt-->-1%fieldObject-->[]%fieldString-->deafult%otherDummy-->[]}";

	/** Oracle of SimpleCarvingStateTest at depth 5, fields sorted by name. */
	public static final String ORACLE_DEPTH_5 = "{dummy-->{dc-->{dummy-->{dc-->{dummy-->[]%fieldBoolean-->true%fieldChar-->d%fieldInt-->-1%fieldObject-->[]%fieldString-->deafult%otherDummy-->[]}%myList-->{elementData-->[çççç]%size-->5}%mySimpleState-->999%v-->{capacityIncrement-->0%elementCount-->5%elementData-->[10ç20ç30ç40ç50]}%words-->{capacityIncrement-->0%elementCount-->2%elementData-->[FooçBoo]}}%fieldBoolean-->true%fieldChar-->d%fieldInt-->-1%fieldObject-->{}%fieldString-->deafult%otherDummy-->{fieldBooleanOther-->false%fieldCharOther-->c%fieldEnum-->three%fieldIntOther-->88%fieldStringOther-->thisIsFoo}}%myList-->{elementData-->[{fieldBooleanOther-->false%fieldCharOther-->c%fieldEnum-->three%fieldIntOther-->88%fieldStringOther-->thisIsFoo}ç{fieldBooleanOther-->false%fieldCharOther-->c%fieldEnum-->three%fieldIntOther-->88%fieldStringOther-->thisIsFoo}ç{fieldBooleanOther-->false%fieldCharOther-->c%fieldEnum-->three%fieldIntOther-->88%fieldStringOther-->thisIsFoo}ç{fieldBooleanOther-->false%fieldCharOther-->c%fieldEnum-->three%fieldIntOther-->88%fieldStringOther-->thisIsFoo}ç{fieldBooleanOther-->false%fieldCharOther-->c%fieldEnum-->three%fieldIntOther-->88%fieldStringOther-->thisIsFoo}]%size-->5}%mySimpleState-->999%v-->{capacityIncrement-->0%elementCount-->5%elementData-->[10ç20ç30ç40ç50]}%words-->{capacityIncrement-->0%elementCount-->2%elementData-->[FooçBoo]}}%fieldBoolean-->true%fieldChar-->d%fieldInt-->-1%fieldObject-->{}%fieldString-->deafult%otherDummy-->{fieldBooleanOther-->false%fieldCharOther-->c%fieldEnum-->three%fieldIntOther-->88%fieldStringOther-->thisIsFoo}}";

	private static final String INSTRUMENTED_METHOD = "dummyMethodUnderInvivoSession";
	/** Never run: the Governance Manager of {@link #carvingInsideTheGovernanceManagerTest()} denies the session. */
	private static final String INVIVO_TEST_CLASS = "it.cnr.iasi.saks.groucho.carvingStateTests.DummyInvivoTestClass";
	private static final String INVIVO_TEST = "dummyInvivoTest";
	private static final int DEEPER_DEPTH = 5;

	private final DummyClass dummyObject = new DummyClass();

	/**
	 * Carves the state of the instrumented object of the context with the carver under test.
	 *
	 * @param context the context of the in-vivo session, with its maximum carving depth
	 * @return the carved state
	 * @throws Exception if the carver fails
	 */
	protected abstract String carve(Context context) throws Exception;

	/** @return the expected state of the DummyClass at the default depth of the Context */
	protected String oracleDepthDefault() {
		return ORACLE_DEPTH_DEFAULT;
	}

	/** @return the expected state of the DummyClass at depth 5 */
	protected String oracleDepth5() {
		return ORACLE_DEPTH_5;
	}

	private Context context() {
		return new Context(this.dummyObject, this.dummyObject.getClass().getCanonicalName(), INSTRUMENTED_METHOD,
				INVIVO_TEST_CLASS, INVIVO_TEST);
	}

	private Context deeperContext() {
		return new Context(this.dummyObject, this.dummyObject.getClass().getCanonicalName(), INSTRUMENTED_METHOD,
				INVIVO_TEST_CLASS, INVIVO_TEST, DEEPER_DEPTH);
	}

	private String carveOrFail(Context context) {
		try {
			String carvedState = this.carve(context);
			System.out.println("[" + this.getClass().getSimpleName() + "] Carved State: " + carvedState);
			return carvedState;
		} catch (Exception e) {
			e.printStackTrace();
			Assert.fail("The carver failed: " + e);
			return null;
		}
	}

	/** SimpleCarvingStateTest#basicTest: the state at the default depth of the Context. */
	@Test
	public void basicTest() {
		Assert.assertEquals(this.oracleDepthDefault(), this.carveOrFail(this.context()));
	}

	/** SimpleCarvingStateTest#deeperBasicTest: the state at depth 5, with the cycle DummyClass - OtherDummyClass. */
	@Test
	public void deeperBasicTest() {
		Assert.assertEquals(this.oracleDepth5(), this.carveOrFail(this.deeperContext()));
	}

	/**
	 * SimpleCarvingStateTest#otherTest: the state carved by a Governance Manager during the activation check
	 * of an in-vivo session, which is then denied.
	 */
	@Test
	public void carvingInsideTheGovernanceManagerTest() {
		Context context = this.context();
		CarvingDenyActivationGovernanceManager gm = new CarvingDenyActivationGovernanceManager(
				new CarvingDenyActivationGovernanceManager.Carver() {
					@Override
					public String carve(Context c) throws Exception {
						return AbstractCarvingStateTest.this.carve(c);
					}
				});

		gm.runInvivoTestingSession(context);

		System.out.println("[" + this.getClass().getSimpleName() + "] Carved State: " + gm.getCarvedState()
				+ ", context MD:" + context.getMaxCarvingDepth());
		Assert.assertEquals(this.oracleDepthDefault(), gm.getCarvedState());
	}
}
