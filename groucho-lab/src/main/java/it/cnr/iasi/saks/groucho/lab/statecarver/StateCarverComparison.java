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

import it.cnr.iasi.saks.groucho.common.Context;

/**
 * Carves the same Context with the {@link ParametricStateCarver} (the original StateCarver with its depth and
 * final-fields flag set) and with the {@link ConfigurableStateCarver}, to see what the other options change: the
 * two states, their length and the carving time. The ParametricStateCarver gets the depth and the final-fields
 * flag of the options, so the two carvers differ only by the options that the StateCarver does not have.
 *
 * Note: the ParametricStateCarver prints, as the StateCarver, a line for every object and field it visits, so its
 * time includes that output.
 */
public final class StateCarverComparison {

	private final String description;
	private final StateCarverOptions options;
	private final String parametricState;
	private final String configurableState;
	private final long parametricNanos;
	private final long configurableNanos;

	private StateCarverComparison(String description, StateCarverOptions options, String parametricState,
			String configurableState, long parametricNanos, long configurableNanos) {
		this.description = description;
		this.options = options;
		this.parametricState = parametricState;
		this.configurableState = configurableState;
		this.parametricNanos = parametricNanos;
		this.configurableNanos = configurableNanos;
	}

	/**
	 * Carves the context with both carvers: the configurable one with the given options, the parametric one with
	 * their depth (if set) and their final-fields flag.
	 */
	public static StateCarverComparison compare(Context context, StateCarverOptions options) {
		long start = System.nanoTime();
		String parametric;
		try {
			parametric = parametricCarver(context, options).carveAllFields();
		} catch (Exception e) {
			parametric = "<error: " + e + ">";
		}
		long parametricNanos = System.nanoTime() - start;

		start = System.nanoTime();
		String configurable = new ConfigurableStateCarver(context, options).carveAllFields();
		long configurableNanos = System.nanoTime() - start;

		String description = (context == null) ? "no context"
				: context.getInstrumentedClassName() + "." + context.getInstrumentedMethodName() + " depth="
						+ ((options.getDepth() > 0) ? options.getDepth() : context.getMaxCarvingDepth());
		return new StateCarverComparison(description, options, parametric, configurable, parametricNanos,
				configurableNanos);
	}

	/** Carves the context with both carvers, with the options of the configuration. */
	public static StateCarverComparison compare(Context context) {
		return compare(context, StateCarverOptions.fromConfiguration());
	}

	/** @return the ParametricStateCarver with the depth and the final-fields flag of the options */
	public static ParametricStateCarver parametricCarver(Context context, StateCarverOptions options) {
		ParametricStateCarver carver = new ParametricStateCarver(context);
		if (options.getDepth() > 0) {
			carver.setMaxCarvingDepth(options.getDepth());
		}
		carver.setProcessFinalFields(options.isProcessFinalFields());
		return carver;
	}

	public String getParametricState() {
		return this.parametricState;
	}

	public String getConfigurableState() {
		return this.configurableState;
	}

	public boolean isSameState() {
		return this.parametricState.equals(this.configurableState);
	}

	public long getParametricNanos() {
		return this.parametricNanos;
	}

	public long getConfigurableNanos() {
		return this.configurableNanos;
	}

	/** @return a report of a few lines, with the two states written in full */
	@Override
	public String toString() {
		return "=== state carver comparison: " + this.description + System.lineSeparator()
				+ line("parametric  ", "ParametricStateCarver, processFinalFields=" + this.options.isProcessFinalFields(),
						this.parametricState, this.parametricNanos)
				+ line("configurable", this.options.toString(), this.configurableState, this.configurableNanos)
				+ "same state: " + this.isSameState() + System.lineSeparator();
	}

	private static String line(String label, String what, String state, long nanos) {
		return label + " (" + what + ", length=" + state.length() + ", ms="
				+ String.format("%.3f", nanos / 1e6) + "): " + state + System.lineSeparator();
	}
}
