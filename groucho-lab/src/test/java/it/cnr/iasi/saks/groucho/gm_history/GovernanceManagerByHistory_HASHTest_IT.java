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

import it.cnr.iasi.saks.groucho.lsh.exceptions.LSHException;
import it.cnr.iasi.saks.groucho.lsh.rest_client.StateObserverRestClientFactory;
import org.junit.Assert;
import org.junit.Test;

import it.cnr.iasi.saks.groucho.common.StateCarver;

/**
 * Runs the {@link AbstractGovernanceManagerHistoryTest_IT} suite on
 * {@link GovernanceManagerByHistory_HASH}, which sends a 64-bit FNV-1a hash of the carved state
 * to the LSH endpoints. It also checks the properties of the hash.
 */
public class GovernanceManagerByHistory_HASHTest_IT extends AbstractGovernanceManagerHistoryTest_IT {

	/** Exactly 16 lowercase hexadecimal digits: the format of a 64-bit hash produced by processState. */
	private static final String HEX_64_BIT_REGEX = "[0-9a-f]{16}";

	/** @return a new {@link GovernanceManagerByHistory_HASH}, the manager verified by this suite */
	@Override
	protected AbstractGovernanceManagerHistory createGovernanceManager() {
		return new GovernanceManagerByHistory_HASH();
	}

	/**
	 * Marks the state through the {@code StateObserverLSH} endpoints, the same ones that
	 * {@link GovernanceManagerByHistory_HASH} queries: the server receives the hash of the state.
	 */
	@Override
	protected void markOnServer(String processedState) throws LSHException {
		new StateObserverRestClientFactory(testServerUrlBasePath()).getStateObserverLSH().markState(processedState);
	}

	/**
	 * Checks the hash against the reference vectors of the 64-bit FNV-1a algorithm: the value must
	 * not depend on the JVM, because the server keeps the marked hashes across runs.
	 */
	@Test
	public void processStateKnownVectorsTest() {
		// reference vectors of the 64-bit FNV-1a algorithm
		Assert.assertEquals("cbf29ce484222325", this.gm.processState(""));
		Assert.assertEquals("af63dc4c8601ec8c", this.gm.processState("a"));
		Assert.assertEquals("85944171f73967e8", this.gm.processState("foobar"));
	}

	/**
	 * The hash of a real carved state must be 16 hexadecimal digits: only such characters can travel
	 * safely in the path of the LSH endpoints.
	 */
	@Test
	public void processStateIsHex64BitTest() throws ClassNotFoundException {
		String carvedState = new StateCarver(this.createContext(this.createDefaultObject())).carveAllFields();

		String processedState = this.gm.processState(carvedState);

		Assert.assertTrue("Invalid hash: " + processedState, processedState.matches(HEX_64_BIT_REGEX));
	}

	/**
	 * The default and the different state of the suite must have different hashes: otherwise marking
	 * one would hide the other and {@code differentStateIsActivatedTest} would fail.
	 */
	@Test
	public void differentStatesHaveDifferentHashesTest() throws ClassNotFoundException {
		String carvedState = new StateCarver(this.createContext(this.createDefaultObject())).carveAllFields();
		String differentCarvedState = new StateCarver(this.createContext(this.createDifferentObject())).carveAllFields();

		Assert.assertNotEquals(this.gm.processState(carvedState), this.gm.processState(differentCarvedState));
	}
}
