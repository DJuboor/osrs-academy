/*
 * Copyright (c) 2018 Abex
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

import com.google.common.annotations.VisibleForTesting;
import java.time.Instant;
import java.util.EnumMap;
import java.util.HashMap;
import java.util.Locale;
import java.util.Map;
import java.util.Set;
import javax.annotation.Nullable;
import javax.inject.Inject;
import javax.inject.Singleton;
import lombok.extern.slf4j.Slf4j;
import net.runelite.api.Client;
import net.runelite.client.Notifier;
import net.runelite.client.config.ConfigManager;
import net.runelite.client.game.ItemManager;
import net.runelite.client.plugins.timetracking.SummaryState;
import net.runelite.client.plugins.timetracking.Tab;
import net.runelite.client.plugins.timetracking.TimeTrackingConfig;

/**
 * academy: RuneLite's farming tracker on this world's growth. The world sends every patch's varbit at login and on
 * each change, wherever the player is, so every patch is read on every tick (RuneLite reads the patches of the region
 * the player stands in). Growth is the server's (content.skill.farming.CropGrowth): every five minutes, from the first
 * whole five minutes after login, a patch grows a stage once the time it was due is less than four minutes away; it is
 * next due a stage's minutes (PatchType) over the world's farming_growth dial later. So a stage seen to change is next
 * due then; a change found at login (the server's catch-up for the time away) is due at once, at the first cycle.
 * Saved per account: timetracking.rsprofile.&lt;account&gt;.patch.&lt;varbit&gt; = value:due:seen (epoch seconds; seen: when it changed).
 */
@Slf4j
@Singleton
public class FarmingTracker
{
	/** The server's FarmingTrackerVarps.GROWTH: the world's farming_growth dial in hundredths, sent at login. */
	public static final int GROWTH_VARP = 3460;
	/** CropGrowth's cycle: 500 ticks of 600 ms. */
	static final int CYCLE_SECONDS = 300;
	/** CropGrowth grows a patch at a cycle less than this before it is due. */
	static final int EARLY_SECONDS = 240;
	/** Weeds come back a stage each cycle (Patch.grow: due a minute after the last). */
	static final int WEEDS_STEP_SECONDS = 60;
	/** Changes this many ticks after login are the server's catch-up, not growth seen. */
	private static final int LOGIN_TICKS = 5;
	private static final String GROWTH_KEY = "growth";
	private static final String COMPOST_DONE = ".done";

	private final Client client;
	private final ItemManager itemManager;
	private final ConfigManager configManager;
	private final TimeTrackingConfig config;
	private final FarmingWorld farmingWorld;
	private final Notifier notifier;
	private final CompostTracker compostTracker;
	private final PaymentTracker paymentTracker;

	private final Map<Tab, SummaryState> summaries = new EnumMap<>(Tab.class);

	/**
	 * The time at which all patches of a particular type will be ready to be harvested,
	 * or {@code -1} if we have no data about any patch of the given type.
	 */
	private final Map<Tab, Long> completionTimes = new EnumMap<>(Tab.class);
	final Map<FarmingPatch, Boolean> wasNotified = new HashMap<>();

	/** When this session's growth cycles fall (any one of them), or 0 before a login is seen. */
	private long cyclePhase;
	private int loginTick = -1;
	private boolean firstNotifyCheck = true;

	@Inject
	FarmingTracker(Client client, ItemManager itemManager, ConfigManager configManager, TimeTrackingConfig config,
		FarmingWorld farmingWorld, Notifier notifier, CompostTracker compostTracker, PaymentTracker paymentTracker)
	{
		this.client = client;
		this.itemManager = itemManager;
		this.configManager = configManager;
		this.config = config;
		this.farmingWorld = farmingWorld;
		this.notifier = notifier;
		this.compostTracker = compostTracker;
		this.paymentTracker = paymentTracker;
	}

	public FarmingTabPanel createTabPanel(Tab tab)
	{
		return new FarmingTabPanel(this, compostTracker, paymentTracker, itemManager, configManager, config, farmingWorld.getTabs().get(tab));
	}

	/**
	 * A login: CropGrowth's first cycle comes at the next whole five minutes of the hour, at this second
	 * (CropGrowth.getInitialRunDelay counts whole minutes), then every five minutes.
	 */
	public void loggedIn(long unixNow)
	{
		long minute = unixNow / 60;
		cyclePhase = (minute + 5 - minute % 5) * 60 + unixNow % 60;
		loginTick = client.getTickCount();
	}

	/**
	 * Reads every patch on a tick. Returns true if any data was changed.
	 */
	public boolean updateData()
	{
		if (configManager.getRSProfileKey() == null)
		{
			return false;
		}
		boolean changed = false;
		final long unixNow = Instant.now().getEpochSecond();
		final boolean atLogin = loginTick < 0 || client.getTickCount() - loginTick <= LOGIN_TICKS;

		int growth = client.getVarpValue(GROWTH_VARP);
		if (growth > 0 && !Integer.toString(growth).equals(configManager.getRSProfileConfiguration(TimeTrackingConfig.CONFIG_GROUP, GROWTH_KEY)))
		{
			configManager.setRSProfileConfiguration(TimeTrackingConfig.CONFIG_GROUP, GROWTH_KEY, Integer.toString(growth));
			changed = true;
		}

		changed |= compostTracker.update();
		changed |= paymentTracker.update();

		for (FarmingPatch patch : farmingWorld.getPatches())
		{
			final int value = client.getVarbitValue(patch.getVarbit());
			final PatchState now = patch.getImplementation().forVarbitValue(value);
			if (now == null)
			{
				continue;
			}
			final String key = patch.configKey();
			final Stored stored = Stored.parse(configManager.getRSProfileConfiguration(TimeTrackingConfig.CONFIG_GROUP, key));

			if (stored != null && stored.value == value)
			{
				continue; // unchanged: nothing written (the settings file is written whole on each change)
			}

			if (patch.getImplementation() == PatchImplementation.COMPOST)
			{
				markCompostDone(patch, stored, value);
			}

			// a stage seen to change is next due a stage on; the server's catch-up at login grows again at the first cycle
			PatchState was = stored == null ? null : patch.getImplementation().forVarbitValue(stored.value);
			long due = atLogin || stored == null ? unixNow : unixNow + stepSeconds(now, growth(null));
			if (!atLogin && stored != null && was != null && was.getProduce() == now.getProduce()
				&& now.getCropState() == CropState.HARVESTABLE && was.getCropState() == CropState.HARVESTABLE && now.getStage() < was.getStage())
			{
				// picked: a grown patch is grown again at each due cycle, full or not, so the next fruit comes on that beat
				long step = stepSeconds(now, growth(null));
				due = stored.due;
				for (int guard = 0; step > 0 && growsAt(cyclePhase, due) <= unixNow && guard < 10_000; guard++)
				{
					due = growsAt(cyclePhase, due) + step;
				}
			}
			configManager.setRSProfileConfiguration(TimeTrackingConfig.CONFIG_GROUP, key, new Stored(value, due, unixNow).toString());
			wasNotified.put(patch, false);
			changed = true;
		}

		if (changed)
		{
			updateCompletionTime();
		}
		return changed;
	}

	/** A closed bin's compost is done once it shows 14 or 15 again; the mark lasts while it does. */
	private void markCompostDone(FarmingPatch patch, @Nullable Stored stored, int value)
	{
		String key = patch.configKey() + COMPOST_DONE;
		boolean wasShut = stored != null && (stored.value == 0x40 || isCompostDone(patch, configManager.getRSProfileKey()));
		if (wasShut && PatchImplementation.doneCompost(value) != null)
		{
			configManager.setRSProfileConfiguration(TimeTrackingConfig.CONFIG_GROUP, key, "true");
		}
		else if (value != 0x40)
		{
			configManager.unsetRSProfileConfiguration(TimeTrackingConfig.CONFIG_GROUP, key);
		}
	}

	private boolean isCompostDone(FarmingPatch patch, String profile)
	{
		return "true".equals(configManager.getConfiguration(TimeTrackingConfig.CONFIG_GROUP, profile, patch.configKey() + COMPOST_DONE));
	}

	/** The world's growth speed for an account (1 before a world that sends it). */
	double growth(@Nullable String profile)
	{
		String v = profile == null
			? configManager.getRSProfileConfiguration(TimeTrackingConfig.CONFIG_GROUP, GROWTH_KEY)
			: configManager.getConfiguration(TimeTrackingConfig.CONFIG_GROUP, profile, GROWTH_KEY);
		try
		{
			int hundredths = v == null ? 100 : Integer.parseInt(v);
			return hundredths > 0 ? hundredths / 100.0 : 1.0;
		}
		catch (NumberFormatException e)
		{
			return 1.0;
		}
	}

	/** The seconds from one growth of this state to the next was due (Scaling.farmMillis of the stage's minutes). */
	static long stepSeconds(PatchState state, double growth)
	{
		if (state.getProduce() == Produce.WEEDS)
		{
			return WEEDS_STEP_SECONDS;
		}
		return Math.round(state.getTickRate() * 60 / growth);
	}

	/** The first cycle after a time. */
	@VisibleForTesting
	static long nextCycle(long phase, long after)
	{
		long k = Math.floorDiv(after - phase, CYCLE_SECONDS) + 1;
		return phase + k * CYCLE_SECONDS;
	}

	/** When a patch due at a time grows: the first cycle it is less than four minutes from being due. */
	@VisibleForTesting
	static long growsAt(long phase, long due)
	{
		return nextCycle(phase, due - EARLY_SECONDS);
	}

	@Nullable
	public PatchPrediction predictPatch(FarmingPatch patch)
	{
		return predictPatch(patch, configManager.getRSProfileKey());
	}

	@Nullable
	public PatchPrediction predictPatch(FarmingPatch patch, String profile)
	{
		if (profile == null)
		{
			return null;
		}
		final Stored stored = Stored.parse(configManager.getConfiguration(TimeTrackingConfig.CONFIG_GROUP, profile, patch.configKey()));
		if (stored == null)
		{
			return null;
		}
		PatchState state = patch.getImplementation().forVarbitValue(stored.value);
		if (patch.getImplementation() == PatchImplementation.COMPOST && isCompostDone(patch, profile))
		{
			state = PatchImplementation.doneCompost(stored.value);
		}
		if (state == null)
		{
			return null;
		}
		return predict(state, stored.due, Instant.now().getEpochSecond(), cyclePhase, growth(profile));
	}

	/** Where a state seen with a growth due at a time has got to by now, and when it is done. */
	@VisibleForTesting
	static PatchPrediction predict(PatchState state, long due, long unixNow, long phase, double growth)
	{
		int stage = state.getStage();
		final int stages = state.getStages();
		final long step = stepSeconds(state, growth);
		long doneEstimate = 0;
		if (state.getTickRate() > 0 && stage < stages - 1)
		{
			long at = growsAt(phase, due);
			int predicted = stage;
			while (predicted < stages - 1)
			{
				predicted++;
				if (at <= unixNow)
				{
					stage = predicted;
				}
				doneEstimate = at;
				at = growsAt(phase, at + step);
			}
		}
		return new PatchPrediction(state.getProduce(), state.getCropState(), doneEstimate, stage, stages);
	}

	public void loadCompletionTimes()
	{
		summaries.clear();
		completionTimes.clear();
		updateCompletionTime();
	}

	public SummaryState getSummary(Tab patchType)
	{
		SummaryState summary = summaries.get(patchType);
		return summary == null ? SummaryState.UNKNOWN : summary;
	}

	/**
	 * Gets the overall completion time for the given patch type.
	 *
	 * @see #completionTimes
	 */
	public long getCompletionTime(Tab patchType)
	{
		Long completionTime = completionTimes.get(patchType);
		return completionTime == null ? -1 : completionTime;
	}

	/**
	 * Updates the overall completion time for the given patch type.
	 *
	 * @see #completionTimes
	 */
	private void updateCompletionTime()
	{
		for (Map.Entry<Tab, Set<FarmingPatch>> tab : farmingWorld.getTabs().entrySet())
		{
			long extremumCompletionTime = config.preferSoonest() ? Long.MAX_VALUE : 0;
			boolean allUnknown = true;
			boolean allEmpty = true;

			for (FarmingPatch patch : tab.getValue())
			{
				PatchPrediction prediction = predictPatch(patch);
				if (prediction == null || prediction.getProduce().getItemID() < 0)
				{
					continue; // unknown state
				}

				allUnknown = false;

				if (prediction.getProduce() != Produce.WEEDS
					&& prediction.getProduce() != Produce.SCARECROW
					&& prediction.getCropState() != CropState.EMPTY
					&& prediction.getCropState() != CropState.FILLING)
				{
					allEmpty = false;

					// update max duration if this patch takes longer to grow
					if (config.preferSoonest())
					{
						extremumCompletionTime = Math.min(extremumCompletionTime, prediction.getDoneEstimate());
					}
					else
					{
						extremumCompletionTime = Math.max(extremumCompletionTime, prediction.getDoneEstimate());
					}
				}
			}

			final SummaryState state;
			final long completionTime;

			if (allUnknown)
			{
				state = SummaryState.UNKNOWN;
				completionTime = -1L;
			}
			else if (allEmpty)
			{
				state = SummaryState.EMPTY;
				completionTime = -1L;
			}
			else if (extremumCompletionTime <= Instant.now().getEpochSecond())
			{
				state = SummaryState.COMPLETED;
				completionTime = 0;
			}
			else
			{
				state = SummaryState.IN_PROGRESS;
				completionTime = extremumCompletionTime;
			}
			summaries.put(tab.getKey(), state);
			completionTimes.put(tab.getKey(), completionTime);
		}
	}

	/** A chat line for each patch, of the account logged in, turned ready, diseased or dead since it was last seen to change. */
	public void checkCompletion()
	{
		String profile = configManager.getRSProfileKey();
		if (profile == null)
		{
			return;
		}
		long unixNow = Instant.now().getEpochSecond();
		for (FarmingPatch patch : farmingWorld.getPatches())
		{
			PatchPrediction prediction = predictPatch(patch, profile);
			if (prediction == null
				|| prediction.getProduce() == Produce.WEEDS
				|| unixNow <= prediction.getDoneEstimate()
				|| wasNotified.getOrDefault(patch, false)
				|| prediction.getCropState() == CropState.FILLING
				|| prediction.getCropState() == CropState.EMPTY)
			{
				continue;
			}

			wasNotified.put(patch, true);

			boolean shouldNotify = Boolean.TRUE.equals(configManager.getConfiguration(TimeTrackingConfig.CONFIG_GROUP, profile, patch.notifyConfigKey(), Boolean.class));
			if (!firstNotifyCheck && shouldNotify)
			{
				sendNotification(prediction, patch);
			}
		}
		firstNotifyCheck = false;
	}

	@VisibleForTesting
	void sendNotification(PatchPrediction prediction, FarmingPatch patch)
	{
		final StringBuilder stringBuilder = new StringBuilder()
			.append("Your ")
			.append(prediction.getProduce().getName());

		switch (prediction.getCropState())
		{
			case HARVESTABLE:
			case GROWING:
				if (prediction.getProduce().getName().toLowerCase(Locale.ENGLISH).contains("compost")
					|| prediction.getProduce() == Produce.ROTTEN_TOMATO)
				{
					stringBuilder.append(" is ready to collect in ");
				}
				else
				{
					stringBuilder.append(" is ready to harvest in ");
				}
				break;
			case DISEASED:
				stringBuilder.append(" has become diseased in ");
				break;
			case DEAD:
				stringBuilder.append(" has died in ");
				break;
			default:
				// EMPTY and FILLING are caught above
				throw new IllegalStateException();
		}

		stringBuilder.append(patch.getRegion().isDefinite() ? "the " : "")
			.append(patch.getRegion().getName())
			.append('.');

		notifier.notify(stringBuilder.toString());
	}

	/** A patch's saved reading: its varbit value, when its next growth was due, when that value was first read. */
	@VisibleForTesting
	static final class Stored
	{
		final int value;
		final long due;
		final long seen;

		Stored(int value, long due, long seen)
		{
			this.value = value;
			this.due = due;
			this.seen = seen;
		}

		@Nullable
		static Stored parse(@Nullable String s)
		{
			if (s == null)
			{
				return null;
			}
			String[] parts = s.split(":");
			try
			{
				if (parts.length == 3)
				{
					return new Stored(Integer.parseInt(parts[0]), Long.parseLong(parts[1]), Long.parseLong(parts[2]));
				}
			}
			catch (NumberFormatException e)
			{
				// a hand-edited value: unknown
			}
			return null;
		}

		@Override
		public String toString()
		{
			return value + ":" + due + ":" + seen;
		}
	}
}
