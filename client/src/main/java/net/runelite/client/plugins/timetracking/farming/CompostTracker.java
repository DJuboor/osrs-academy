/*
 * Copyright (c) 2022 LlemonDuck
 * All rights reserved.
 *
 * Redistribution and use in source and binary forms, with or without
 * modification, are permitted provided that the following conditions are met:
 *
 * 1. Redistributions of source code must retain the above copyright notice, this
 *     list of conditions and the following disclaimer.
 *  2. Redistributions in binary form must reproduce the above copyright notice,
 *     this list of conditions and the following disclaimer in the documentation
 *     and/or other materials provided with the distribution.
 *
 *  THIS SOFTWARE IS PROVIDED BY THE COPYRIGHT HOLDERS AND CONTRIBUTORS "AS IS" AND
 *  ANY EXPRESS OR IMPLIED WARRANTIES, INCLUDING, BUT NOT LIMITED TO, THE IMPLIED
 *  WARRANTIES OF MERCHANTABILITY AND FITNESS FOR A PARTICULAR PURPOSE ARE
 *  DISCLAIMED. IN NO EVENT SHALL THE COPYRIGHT OWNER OR CONTRIBUTORS BE LIABLE FOR
 *  ANY DIRECT, INDIRECT, INCIDENTAL, SPECIAL, EXEMPLARY, OR CONSEQUENTIAL DAMAGES
 *  (INCLUDING, BUT NOT LIMITED TO, PROCUREMENT OF SUBSTITUTE GOODS OR SERVICES;
 *  LOSS OF USE, DATA, OR PROFITS; OR BUSINESS INTERRUPTION) HOWEVER CAUSED AND
 *  ON ANY THEORY OF LIABILITY, WHETHER IN CONTRACT, STRICT LIABILITY, OR TORT
 *  (INCLUDING NEGLIGENCE OR OTHERWISE) ARISING IN ANY WAY OUT OF THE USE OF THIS
 *  SOFTWARE, EVEN IF ADVISED OF THE POSSIBILITY OF SUCH DAMAGE.
 */
package net.runelite.client.plugins.timetracking.farming;

import javax.annotation.Nullable;
import javax.inject.Inject;
import javax.inject.Singleton;
import net.runelite.api.Client;
import net.runelite.client.config.ConfigManager;
import net.runelite.client.plugins.timetracking.TimeTrackingConfig;

/**
 * academy: compost on each patch as the world sends it (the server's FarmingTrackerVarps: three bits a patch, ten
 * patches a varp from CARE_VARP, in the server's FarmingPatch order: compost in the low two, 1 compost and 2
 * supercompost, protection paid in the third), kept per account so it shows when logged out. RuneLite reads chat and
 * menu clicks for it; this world says.
 */
@Singleton
public class CompostTracker
{
	/** The server's FarmingTrackerVarps.CARE: the first of the patch-care varps. */
	public static final int CARE_VARP = 3470;
	static final int PATCHES_PER_VARP = 10;

	private final Client client;
	private final FarmingWorld farmingWorld;
	private final ConfigManager configManager;

	@Inject
	CompostTracker(Client client, FarmingWorld farmingWorld, ConfigManager configManager)
	{
		this.client = client;
		this.farmingWorld = farmingWorld;
		this.configManager = configManager;
	}

	/** A patch's three care bits from the varps the world sent. */
	static int careBits(Client client, FarmingPatch fp)
	{
		int i = fp.getServerOrdinal();
		return (client.getVarpValue(CARE_VARP + i / PATCHES_PER_VARP) >>> ((i % PATCHES_PER_VARP) * 3)) & 7;
	}

	private static String configKey(FarmingPatch fp)
	{
		return fp.configKey() + "." + TimeTrackingConfig.COMPOST;
	}

	/** Saves each patch's compost as sent. Returns true if any changed. */
	boolean update()
	{
		boolean changed = false;
		for (FarmingPatch fp : farmingWorld.getPatches())
		{
			if (fp.getServerOrdinal() < 0)
			{
				continue;
			}
			int c = careBits(client, fp) & 3;
			CompostState state = c == 1 ? CompostState.COMPOST : c == 2 ? CompostState.SUPERCOMPOST : null;
			if (state != getCompostState(fp))
			{
				setCompostState(fp, state);
				changed = true;
			}
		}
		return changed;
	}

	public void setCompostState(FarmingPatch fp, @Nullable CompostState state)
	{
		if (state == null)
		{
			configManager.unsetRSProfileConfiguration(TimeTrackingConfig.CONFIG_GROUP, configKey(fp));
		}
		else
		{
			configManager.setRSProfileConfiguration(TimeTrackingConfig.CONFIG_GROUP, configKey(fp), state);
		}
	}

	@Nullable
	public CompostState getCompostState(FarmingPatch fp)
	{
		return configManager.getRSProfileConfiguration(
			TimeTrackingConfig.CONFIG_GROUP,
			configKey(fp),
			CompostState.class
		);
	}
}
