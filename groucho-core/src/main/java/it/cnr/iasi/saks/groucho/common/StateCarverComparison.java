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
package it.cnr.iasi.saks.groucho.common;

/**
 * Carves the same Context with the original {@link StateCarver} and with the {@link ConfigurableStateCarver},
 * to see what the options change: the two states, their length and the carving time.
 *
 * Note: the StateCarver prints a line for every object and field it visits, so its time includes that output.
 */
public final class StateCarverComparison {

	private final String description;
	private final StateCarverOptions options;
	private final String originalState;
	private final String configurableState;
	private final long originalNanos;
	private final long configurableNanos;

	private StateCarverComparison(String description, StateCarverOptions options, String originalState,
			String configurableState, long originalNanos, long configurableNanos) {
		this.description = description;
		this.options = options;
		this.originalState = originalState;
		this.configurableState = configurableState;
		this.originalNanos = originalNanos;
		this.configurableNanos = configurableNanos;
	}

	/** Carves the context with both carvers; the configurable one uses the given options. */
	public static StateCarverComparison compare(Context context, StateCarverOptions options) {
		long start = System.nanoTime();
		String original;
		try {
			original = new StateCarver(context).carveAllFields();
		} catch (Exception e) {
			original = "<error: " + e + ">";
		}
		long originalNanos = System.nanoTime() - start;

		start = System.nanoTime();
		String configurable = new ConfigurableStateCarver(context, options).carveAllFields();
		long configurableNanos = System.nanoTime() - start;

		String description = (context == null) ? "no context"
				: context.getInstrumentedClassName() + "." + context.getInstrumentedMethodName() + " depth="
						+ context.getMaxCarvingDepth();
		return new StateCarverComparison(description, options, original, configurable, originalNanos,
				configurableNanos);
	}

	/** Carves the context with both carvers; the configurable one uses the options of the configuration. */
	public static StateCarverComparison compare(Context context) {
		return compare(context, StateCarverOptions.fromConfiguration());
	}

	public String getOriginalState() {
		return this.originalState;
	}

	public String getConfigurableState() {
		return this.configurableState;
	}

	public boolean isSameState() {
		return this.originalState.equals(this.configurableState);
	}

	public long getOriginalNanos() {
		return this.originalNanos;
	}

	public long getConfigurableNanos() {
		return this.configurableNanos;
	}

	/** @return a report of a few lines, with the two states written in full */
	@Override
	public String toString() {
		return "=== state carver comparison: " + this.description + System.lineSeparator()
				+ line("original    ", "StateCarver", this.originalState, this.originalNanos)
				+ line("configurable", this.options.toString(), this.configurableState, this.configurableNanos)
				+ "same state: " + this.isSameState() + System.lineSeparator();
	}

	private static String line(String label, String what, String state, long nanos) {
		return label + " (" + what + ", length=" + state.length() + ", ms="
				+ String.format("%.3f", nanos / 1e6) + "): " + state + System.lineSeparator();
	}
}
