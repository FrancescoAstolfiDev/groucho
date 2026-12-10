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

import java.util.ArrayList;
import java.util.Collections;
import java.util.List;

import it.cnr.iasi.saks.groucho.config.PropertyUtil;

/**
 * Options of the {@link ConfigurableStateCarver}. Each option enables one behaviour that the original
 * {@link StateCarver} does not have: with every option disabled ({@link #original()}) the
 * ConfigurableStateCarver produces exactly the state of the StateCarver.
 *
 * The options are generic: they describe how to walk any graph of Java objects, not a particular
 * application. What is specific to an application (which packages to leave out, the carving depth) is
 * given in its configuration file.
 *
 * Every option can be read from the configuration ({@link #fromConfiguration()}): first among the system
 * properties (-D on the command line), then in the groucho configuration file.
 */
public class StateCarverOptions {

	public static final String PREFIX = "groucho.statecarver.";

	/** Also the final fields: the StateCarver skips them. */
	public static final String PROCESS_FINAL_FIELDS_LABEL = PREFIX + "processFinalFields";
	/** Leaves out the static fields: the StateCarver keeps the non-final ones. */
	public static final String SKIP_STATIC_FIELDS_LABEL = PREFIX + "skipStaticFields";
	/** Also the fields declared in the superclasses: the StateCarver reads only the class of the object. */
	public static final String PROCESS_SUPERCLASS_FIELDS_LABEL = PREFIX + "processSuperclassFields";
	/** Leaves out the fields added by the instrumentation: synthetic fields, and fields whose name starts with "$$" (CROCHET). */
	public static final String SKIP_INSTRUMENTATION_FIELDS_LABEL = PREFIX + "skipInstrumentationFields";
	/** Writes the class of every object before its fields: Wall{...}, Ground{...}. */
	public static final String WRITE_CLASS_NAMES_LABEL = PREFIX + "writeClassNames";
	/** Expands the elements of nested arrays (e.g. Square[][]): the StateCarver writes every inner array as {}. */
	public static final String EXPAND_NESTED_ARRAYS_LABEL = PREFIX + "expandNestedArrays";
	/** Writes the elements of a Collection or Map, instead of its internal fields (elementData, table, ...). */
	public static final String COLLECTIONS_BY_CONTENT_LABEL = PREFIX + "collectionsByContent";
	/** Writes Boolean, Character and enum objects by value: the StateCarver writes their (final) fields. */
	public static final String SCALARS_BY_VALUE_LABEL = PREFIX + "scalarsByValue";
	/**
	 * Leaves out the empty containers: an empty array, and with collectionsByContent an empty Collection or Map.
	 * A field holding one is not written, an element is left out, a map entry keeps only its key. Only the size
	 * counts: a container whose elements are all null or excluded is still written, as [].
	 */
	public static final String SKIP_EMPTY_CONTAINERS_LABEL = PREFIX + "skipEmptyContainers";
	/** Writes a marker for an object already on the path from the root, instead of carving it again. */
	public static final String DETECT_CYCLES_LABEL = PREFIX + "detectCycles";
	/** Comma separated prefixes of class names (e.g. java.util.concurrent): objects of those classes are not carved. */
	public static final String EXCLUDED_PACKAGES_LABEL = PREFIX + "excludedPackages";
	/** Comma separated fields not carved, as declaringClass.field (e.g. nl.tudelft.jpacman.board.Square.neighbours). */
	public static final String EXCLUDED_FIELDS_LABEL = PREFIX + "excludedFields";
	/**
	 * Carving depth that replaces the one of the Context, if greater than 0. Needed because the callback of
	 * groucho-core (CrochetMethodVisitor.invokeCallback) always builds the Context with depth 1, whatever the
	 * carvingDepth of the annotation or of the JSON model.
	 */
	public static final String DEPTH_LABEL = PREFIX + "depth";

	private boolean processFinalFields = false;
	private boolean skipStaticFields = false;
	private boolean processSuperclassFields = false;
	private boolean skipInstrumentationFields = false;
	private boolean writeClassNames = false;
	private boolean expandNestedArrays = false;
	private boolean collectionsByContent = false;
	private boolean scalarsByValue = false;
	private boolean skipEmptyContainers = false;
	private boolean detectCycles = false;
	private List<String> excludedPackages = new ArrayList<String>();
	private List<String> excludedFields = new ArrayList<String>();
	private int depth = 0;

	/** @return every option disabled: the same state as the original {@link StateCarver} */
	public static StateCarverOptions original() {
		return new StateCarverOptions();
	}

	/** @return every option enabled, no excluded package */
	public static StateCarverOptions all() {
		return new StateCarverOptions().processFinalFields(true).skipStaticFields(true).processSuperclassFields(true)
				.skipInstrumentationFields(true).writeClassNames(true).expandNestedArrays(true)
				.collectionsByContent(true).scalarsByValue(true).skipEmptyContainers(true).detectCycles(true);
	}

	/** @return the options of the configuration; the missing ones are disabled */
	public static StateCarverOptions fromConfiguration() {
		StateCarverOptions options = new StateCarverOptions();
		options.processFinalFields = readFlag(PROCESS_FINAL_FIELDS_LABEL);
		options.skipStaticFields = readFlag(SKIP_STATIC_FIELDS_LABEL);
		options.processSuperclassFields = readFlag(PROCESS_SUPERCLASS_FIELDS_LABEL);
		options.skipInstrumentationFields = readFlag(SKIP_INSTRUMENTATION_FIELDS_LABEL);
		options.writeClassNames = readFlag(WRITE_CLASS_NAMES_LABEL);
		options.expandNestedArrays = readFlag(EXPAND_NESTED_ARRAYS_LABEL);
		options.collectionsByContent = readFlag(COLLECTIONS_BY_CONTENT_LABEL);
		options.scalarsByValue = readFlag(SCALARS_BY_VALUE_LABEL);
		options.skipEmptyContainers = readFlag(SKIP_EMPTY_CONTAINERS_LABEL);
		options.detectCycles = readFlag(DETECT_CYCLES_LABEL);
		addAll(options.excludedPackages, read(EXCLUDED_PACKAGES_LABEL));
		addAll(options.excludedFields, read(EXCLUDED_FIELDS_LABEL));
		String depth = read(DEPTH_LABEL);
		options.depth = (depth == null) ? 0 : Integer.parseInt(depth);
		return options;
	}

	private static void addAll(List<String> list, String csv) {
		if (csv != null) {
			for (String item : csv.split(",")) {
				if (!item.trim().isEmpty()) {
					list.add(item.trim());
				}
			}
		}
	}

	/** @return the value from the command line (-D), otherwise from the configuration file, otherwise null */
	private static String read(String label) {
		String value = System.getProperty(label);
		if ((value == null) || value.trim().isEmpty()) {
			value = PropertyUtil.getInstance().getProperty(label);
		}
		return ((value == null) || value.trim().isEmpty()) ? null : value.trim();
	}

	private static boolean readFlag(String label) {
		return Boolean.parseBoolean(read(label));
	}

	// ---------------------------------------------------------------- setters (fluent)

	public StateCarverOptions processFinalFields(boolean value) {
		this.processFinalFields = value;
		return this;
	}

	public StateCarverOptions skipStaticFields(boolean value) {
		this.skipStaticFields = value;
		return this;
	}

	public StateCarverOptions processSuperclassFields(boolean value) {
		this.processSuperclassFields = value;
		return this;
	}

	public StateCarverOptions skipInstrumentationFields(boolean value) {
		this.skipInstrumentationFields = value;
		return this;
	}

	public StateCarverOptions writeClassNames(boolean value) {
		this.writeClassNames = value;
		return this;
	}

	public StateCarverOptions expandNestedArrays(boolean value) {
		this.expandNestedArrays = value;
		return this;
	}

	public StateCarverOptions collectionsByContent(boolean value) {
		this.collectionsByContent = value;
		return this;
	}

	public StateCarverOptions scalarsByValue(boolean value) {
		this.scalarsByValue = value;
		return this;
	}

	public StateCarverOptions skipEmptyContainers(boolean value) {
		this.skipEmptyContainers = value;
		return this;
	}

	public StateCarverOptions detectCycles(boolean value) {
		this.detectCycles = value;
		return this;
	}

	/** @param prefixes prefixes of class names, e.g. "java.util.concurrent" */
	public StateCarverOptions excludePackages(String... prefixes) {
		for (String p : prefixes) {
			this.excludedPackages.add(p);
		}
		return this;
	}

	/** @param fields fields as declaringClass.field, e.g. "nl.tudelft.jpacman.board.Square.neighbours" */
	public StateCarverOptions excludeFields(String... fields) {
		for (String f : fields) {
			this.excludedFields.add(f);
		}
		return this;
	}

	/** @param value carving depth that replaces the one of the Context; 0 keeps the one of the Context */
	public StateCarverOptions depth(int value) {
		this.depth = value;
		return this;
	}

	// ---------------------------------------------------------------- getters

	/** @return the carving depth that replaces the one of the Context, 0 if none */
	public int getDepth() {
		return this.depth;
	}

	public boolean isProcessFinalFields() {
		return this.processFinalFields;
	}

	public boolean isSkipStaticFields() {
		return this.skipStaticFields;
	}

	public boolean isProcessSuperclassFields() {
		return this.processSuperclassFields;
	}

	public boolean isSkipInstrumentationFields() {
		return this.skipInstrumentationFields;
	}

	public boolean isWriteClassNames() {
		return this.writeClassNames;
	}

	public boolean isExpandNestedArrays() {
		return this.expandNestedArrays;
	}

	public boolean isCollectionsByContent() {
		return this.collectionsByContent;
	}

	public boolean isScalarsByValue() {
		return this.scalarsByValue;
	}

	public boolean isSkipEmptyContainers() {
		return this.skipEmptyContainers;
	}

	public boolean isDetectCycles() {
		return this.detectCycles;
	}

	public List<String> getExcludedPackages() {
		return Collections.unmodifiableList(this.excludedPackages);
	}

	public List<String> getExcludedFields() {
		return Collections.unmodifiableList(this.excludedFields);
	}

	/** @return the enabled options, e.g. "processFinalFields,detectCycles,excludedPackages=[java.util.concurrent]" */
	@Override
	public String toString() {
		StringBuilder s = new StringBuilder();
		append(s, this.processFinalFields, "processFinalFields");
		append(s, this.skipStaticFields, "skipStaticFields");
		append(s, this.processSuperclassFields, "processSuperclassFields");
		append(s, this.skipInstrumentationFields, "skipInstrumentationFields");
		append(s, this.writeClassNames, "writeClassNames");
		append(s, this.expandNestedArrays, "expandNestedArrays");
		append(s, this.collectionsByContent, "collectionsByContent");
		append(s, this.scalarsByValue, "scalarsByValue");
		append(s, this.skipEmptyContainers, "skipEmptyContainers");
		append(s, this.detectCycles, "detectCycles");
		append(s, !this.excludedPackages.isEmpty(), "excludedPackages=" + this.excludedPackages);
		append(s, !this.excludedFields.isEmpty(), "excludedFields=" + this.excludedFields);
		append(s, this.depth > 0, "depth=" + this.depth);
		return (s.length() == 0) ? "original" : s.toString();
	}

	private static void append(StringBuilder s, boolean enabled, String name) {
		if (enabled) {
			if (s.length() > 0) {
				s.append(',');
			}
			s.append(name);
		}
	}
}
