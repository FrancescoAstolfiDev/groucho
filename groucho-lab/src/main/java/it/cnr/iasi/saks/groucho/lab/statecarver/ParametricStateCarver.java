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

import java.lang.reflect.Field;

import it.cnr.iasi.saks.groucho.common.Context;
import it.cnr.iasi.saks.groucho.common.StateCarver;
import it.cnr.iasi.saks.groucho.config.PropertyUtil;

/**
 * The original {@link StateCarver} of groucho-core, with two setters for its parameters: the carving depth
 * ({@link #setMaxCarvingDepth(int)}) and the flag that enables the final fields
 * ({@link #setProcessFinalFields(boolean)}). Everything else, the carving included, is inherited unchanged.
 * <p>
 * The StateCarver takes the depth from the Context, which the callback of groucho-core always builds with
 * depth 1, and never visits the final fields. Its two fields are private and groucho-core is not modified:
 * the setters write them by reflection.
 * <p>
 * {@link #fromConfiguration(Context)} reads the two parameters from the same keys as the
 * {@link ConfigurableStateCarver}: {@value StateCarverOptions#DEPTH_LABEL} and
 * {@value StateCarverOptions#PROCESS_FINAL_FIELDS_LABEL}.
 */
public class ParametricStateCarver extends StateCarver {

	private static final String MAX_CARVING_DEPTH_FIELD = "maxCarvingDepth";
	private static final String PROCESS_FINAL_FIELDS_FIELD = "processFinalFieldsFlag";

	/** The same parameters as the StateCarver: the depth of the Context, final fields skipped. */
	public ParametricStateCarver(Context context) {
		super(context);
	}

	/**
	 * @return a carver with the depth and the final-fields flag of the configuration: first the system properties
	 *         (-D), then the groucho configuration file. Without a depth the one of the Context is kept, without
	 *         the flag the final fields are skipped.
	 */
	public static ParametricStateCarver fromConfiguration(Context context) {
		ParametricStateCarver carver = new ParametricStateCarver(context);
		String depth = read(StateCarverOptions.DEPTH_LABEL);
		if (depth != null) {
			carver.setMaxCarvingDepth(Integer.parseInt(depth.trim()));
		}
		String finals = read(StateCarverOptions.PROCESS_FINAL_FIELDS_LABEL);
		carver.setProcessFinalFields((finals != null) && Boolean.parseBoolean(finals.trim()));
		return carver;
	}

	/** Sets the carving depth, in place of the one of the Context. */
	public void setMaxCarvingDepth(int depth) {
		this.writeField(MAX_CARVING_DEPTH_FIELD, Integer.valueOf(depth));
	}

	/** Enables (true) or disables (false, as in the StateCarver) the final fields. */
	public void setProcessFinalFields(boolean processFinalFields) {
		this.writeField(PROCESS_FINAL_FIELDS_FIELD, Boolean.valueOf(processFinalFields));
	}

	/** @return the carving depth used by {@link #carveAllFields()} */
	public int getMaxCarvingDepth() {
		return ((Integer) this.readField(MAX_CARVING_DEPTH_FIELD)).intValue();
	}

	/** @return true if the final fields are visited */
	public boolean isProcessFinalFields() {
		return ((Boolean) this.readField(PROCESS_FINAL_FIELDS_FIELD)).booleanValue();
	}

	private void writeField(String name, Object value) {
		try {
			Field field = StateCarver.class.getDeclaredField(name);
			field.setAccessible(true);
			field.set(this, value);
		} catch (NoSuchFieldException | IllegalAccessException e) {
			throw new IllegalStateException("StateCarver." + name + " cannot be set", e);
		}
	}

	private Object readField(String name) {
		try {
			Field field = StateCarver.class.getDeclaredField(name);
			field.setAccessible(true);
			return field.get(this);
		} catch (NoSuchFieldException | IllegalAccessException e) {
			throw new IllegalStateException("StateCarver." + name + " cannot be read", e);
		}
	}

	private static String read(String label) {
		String value = System.getProperty(label);
		if ((value == null) || value.trim().isEmpty()) {
			value = PropertyUtil.getInstance().getProperty(label);
		}
		return ((value == null) || value.trim().isEmpty()) ? null : value;
	}
}
