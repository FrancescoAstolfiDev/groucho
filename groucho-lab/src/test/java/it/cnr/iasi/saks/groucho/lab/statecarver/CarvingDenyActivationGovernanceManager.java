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

import it.cnr.iasi.saks.groucho.callback.SimpleGovernanceManager;
import it.cnr.iasi.saks.groucho.common.Context;

/**
 * Governance Manager of the tests that carves the state with a given carver when it evaluates the activation,
 * and then always denies the in-vivo session. It plays the role of TestGovernanceManager_DenyActivation of
 * groucho-core (which can only use the original StateCarver) for any state carver.
 */
public class CarvingDenyActivationGovernanceManager extends SimpleGovernanceManager {

	/** How the state of a context is carved. */
	public interface Carver {
		/**
		 * @param context the context of the session
		 * @return the carved state
		 * @throws Exception if the carver fails
		 */
		String carve(Context context) throws Exception;
	}

	/** Attempts to get the lock of the in-vivo sessions, as in TestGovernanceManager_DenyActivation. */
	private static final int MAX_TENTATIVES = 10;
	private static final long RETRY_PAUSE_MS = 500;

	private final Carver carver;
	private String carvedState = "";

	/** @param carver the carver used at every evaluation, not null */
	public CarvingDenyActivationGovernanceManager(Carver carver) {
		this.carver = carver;
	}

	/** Carves the state of the context and denies the session. @return always false */
	@Override
	public boolean evaluateActivation(Context context) {
		try {
			this.carvedState = this.carver.carve(context);
		} catch (Exception e) {
			e.printStackTrace();
		}
		return false;
	}

	/**
	 * Runs the activation check of the session, retrying while nothing is carved: the session is skipped when
	 * another one holds its lock, which would make the test flaky.
	 */
	@Override
	public void runInvivoTestingSession(Context context) {
		for (int count = 0; (count < MAX_TENTATIVES) && this.carvedState.isEmpty(); count++) {
			super.runInvivoTestingSession(context);
			if (this.carvedState.isEmpty()) {
				System.out.println("The activation of the In-vivo Testing Session was not checked: trying again");
				try {
					Thread.sleep(RETRY_PAUSE_MS);
				} catch (InterruptedException e) {
					Thread.currentThread().interrupt();
					return;
				}
			}
		}
	}

	/** @return the state carved at the last evaluation, empty if none was carved */
	public String getCarvedState() {
		return this.carvedState;
	}
}
