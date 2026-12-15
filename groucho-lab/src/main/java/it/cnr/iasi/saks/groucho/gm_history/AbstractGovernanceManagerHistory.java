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

import it.cnr.iasi.saks.groucho.callback.SimpleGovernanceManager;
import it.cnr.iasi.saks.groucho.lab.statecarver.ConfigurableStateCarver;
import it.cnr.iasi.saks.groucho.lab.statecarver.ParametricStateCarver;
import it.cnr.iasi.saks.groucho.common.Context;
import it.cnr.iasi.saks.groucho.common.StateCarver;
import it.cnr.iasi.saks.groucho.lab.statecarver.StateCarverOptions;
import it.cnr.iasi.saks.groucho.config.PropertyUtil;
import it.cnr.iasi.saks.groucho.lsh.exceptions.LSHException;
import it.cnr.iasi.saks.groucho.lsh.rest_client.StateObserverRestClientFactory;

/**
 * Governance Manager based on the history of the observed states: the in-vivo
 * session is activated only if the carved state has not been seen before.
 *
 * Subclasses choose how to represent the state and which client to use to
 * query the groucho-lsh-rest server.
 *
 * The state is carved by the original StateCarver, by the ConfigurableStateCarver with
 * {@value #STATE_CARVER_LABEL}=configurable (its options are the groucho.statecarver.* properties, see
 * StateCarverOptions), or by the ParametricStateCarver with {@value #STATE_CARVER_LABEL}=parametric (the
 * algorithm of the StateCarver with groucho.statecarver.depth and groucho.statecarver.processFinalFields).
 * The choice and the options are read when the manager is built, from the command line (-D) or from the
 * groucho configuration file.
 */
public abstract class AbstractGovernanceManagerHistory extends SimpleGovernanceManager {

	/**
	 * Which state carver to use: "original" (StateCarver, the default), "configurable" (ConfigurableStateCarver)
	 * or "parametric" (ParametricStateCarver).
	 */
	public static final String STATE_CARVER_LABEL = "groucho.lab.governance.stateCarver";
	public static final String STATE_CARVER_ORIGINAL = "original";
	public static final String STATE_CARVER_CONFIGURABLE = "configurable";
	public static final String STATE_CARVER_PARAMETRIC = "parametric";

	/** States longer than this are abbreviated in the log lines. */
	private static final int MAX_LOGGED_STATE_LENGTH = 300;

	private String processedState = null;

	/** The state carver chosen: one of the STATE_CARVER_* values. */
	private final String stateCarver;

	/** Options of the ConfigurableStateCarver, null if another state carver is used. */
	private final StateCarverOptions carverOptions;

	public AbstractGovernanceManagerHistory() {
		super();
		String carver = System.getProperty(STATE_CARVER_LABEL);
		if ((carver == null) || carver.trim().isEmpty()) {
			carver = PropertyUtil.getInstance().getProperty(STATE_CARVER_LABEL, STATE_CARVER_ORIGINAL);
		}
		carver = carver.trim();
		String description;
		if (STATE_CARVER_CONFIGURABLE.equalsIgnoreCase(carver)) {
			this.stateCarver = STATE_CARVER_CONFIGURABLE;
			this.carverOptions = StateCarverOptions.fromConfiguration();
			description = "ConfigurableStateCarver (" + this.carverOptions + ")";
		} else if (STATE_CARVER_PARAMETRIC.equalsIgnoreCase(carver)) {
			this.stateCarver = STATE_CARVER_PARAMETRIC;
			this.carverOptions = null;
			ParametricStateCarver parametric = ParametricStateCarver.fromConfiguration(null);
			description = "ParametricStateCarver (depth=" + describeDepth(parametric) + ", processFinalFields="
					+ parametric.isProcessFinalFields() + ")";
		} else if (STATE_CARVER_ORIGINAL.equalsIgnoreCase(carver)) {
			this.stateCarver = STATE_CARVER_ORIGINAL;
			this.carverOptions = null;
			description = "StateCarver";
		} else {
			throw new IllegalArgumentException(STATE_CARVER_LABEL + ": unknown state carver \"" + carver
					+ "\", expected " + STATE_CARVER_ORIGINAL + ", " + STATE_CARVER_CONFIGURABLE + " or "
					+ STATE_CARVER_PARAMETRIC);
		}
		System.out.println(this.tag() + "state carver: " + description);
	}

	@Override
	public boolean evaluateActivation(Context context) {
		if (context == null) {
			return false;
		}
		try {
			String carvedState = this.carveState(context);
			if (carvedState == null) {
				return false;
			}
			this.processedState = this.processState(carvedState);
			return this.decideActivation(carvedState, this.processedState);
		} catch (Exception e) {
			// server unreachable or error: no in-vivo session
			System.out.println(this.tag() + "server error: " + e);
			return false;
		}
	}

	/**
	 * Captures the state to evaluate. By default it carves all the fields of the instrumented object,
	 * with the state carver chosen by {@value #STATE_CARVER_LABEL}; subclasses may build a different state.
	 *
	 * @return the state, or null if this invocation must not be evaluated
	 */
	protected String carveState(Context context) throws ClassNotFoundException {
		if (STATE_CARVER_CONFIGURABLE.equals(this.stateCarver)) {
			return new ConfigurableStateCarver(context, this.carverOptions).carveAllFields();
		}
		if (STATE_CARVER_PARAMETRIC.equals(this.stateCarver)) {
			return ParametricStateCarver.fromConfiguration(context).carveAllFields();
		}
		return new StateCarver(context).carveAllFields();
	}

	/** @return true if the state is carved by the ConfigurableStateCarver */
	public boolean isConfigurableStateCarver() {
		return STATE_CARVER_CONFIGURABLE.equals(this.stateCarver);
	}

	/** @return the state carver chosen: {@link #STATE_CARVER_ORIGINAL}, {@link #STATE_CARVER_CONFIGURABLE} or {@link #STATE_CARVER_PARAMETRIC} */
	public String getStateCarver() {
		return this.stateCarver;
	}

	/** @return the depth of the configuration, or "of the Context" if it is not set */
	private static String describeDepth(ParametricStateCarver carver) {
		return (carver.getMaxCarvingDepth() > 0) ? String.valueOf(carver.getMaxCarvingDepth()) : "of the Context";
	}

	/**
	 * @return the state for a log line: as it is if short, otherwise its beginning, its length and its hash
	 *         (equal states have equal hashes, so repeated states can still be recognised in the log)
	 */
	protected static String describeState(String state) {
		if ((state == null) || (state.length() <= MAX_LOGGED_STATE_LENGTH)) {
			return state;
		}
		return state.substring(0, MAX_LOGGED_STATE_LENGTH) + "... (length=" + state.length() + ", hash="
				+ String.format("%08x", state.hashCode()) + ")";
	}

	/**
	 * Decides whether to activate the session for the captured state. By default it
	 * activates it only if the server considers the state new.
	 */
	protected boolean decideActivation(String carvedState, String processedState) throws LSHException {
		boolean isUnknown = this.isStateUnknown(processedState);
		System.out.println(this.tag() + "state: " + describeState(carvedState) + " -> new: " + isUnknown);
		return isUnknown;
	}

	/**
	 * Creates the factory of the REST clients for the groucho-lsh-rest server. The server address
	 * is read from {@value PropertyUtil#LSH_REST_CLIENT_URL_BASE_PATH_LABEL}, first among the system
	 * properties (-D on the command line) and then in the groucho configuration file; when it is
	 * missing, the default client address is used (http://localhost:8080/groucho-state-observer).
	 */
	protected static StateObserverRestClientFactory createClientFactory() {
		String urlBasePath = System.getProperty(PropertyUtil.LSH_REST_CLIENT_URL_BASE_PATH_LABEL);
		if ((urlBasePath == null) || urlBasePath.trim().isEmpty()) {
			urlBasePath = PropertyUtil.getInstance().getProperty(PropertyUtil.LSH_REST_CLIENT_URL_BASE_PATH_LABEL);
		}
		if ((urlBasePath == null) || urlBasePath.trim().isEmpty()) {
			return new StateObserverRestClientFactory();
		}
		return new StateObserverRestClientFactory(urlBasePath.trim());
	}

	/** @return the prefix of the lines printed by this manager. */
	protected String tag() {
		return "[" + this.getClass().getSimpleName() + "] ";
	}

	@Override
	protected void doInvivoTestingSession(Context context) {
		super.doInvivoTestingSession(context);
		try {
			this.markState(this.processedState);
		} catch (LSHException e) {
			// Not rethrown: an exception here would skip the rollback of the session
			// and leave the other threads paused.
			System.out.println(this.tag() + "state not marked: " + e);
		}
	}

	/**
	 * @param carvedState the state produced by the StateCarver
	 * @return the representation of the state to send to the server
	 */
	protected abstract String processState(String carvedState);

	protected abstract boolean isStateUnknown(String processedState) throws LSHException;

	protected abstract void markState(String processedState) throws LSHException;
}
