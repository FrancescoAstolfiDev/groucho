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

import it.cnr.iasi.saks.groucho.common.Context;

/**
 * The tests of SimpleCarvingStateTest on the {@link ConfigurableStateCarver} with every option disabled
 * ({@link StateCarverOptions#original()}): it must give the same states, with the same oracles, as the
 * original StateCarver.
 */
public class ConfigurableStateCarverCarvingStateTest extends AbstractCarvingStateTest {

	@Override
	protected String carve(Context context) {
		return new ConfigurableStateCarver(context, StateCarverOptions.original()).carveAllFields();
	}
}
