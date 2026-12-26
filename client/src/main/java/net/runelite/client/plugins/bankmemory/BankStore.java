/*
 * Copyright (c) 2020, Samuel Holloway
 * All rights reserved.
 *
 * Redistribution and use in source and binary forms, with or without
 * modification, are permitted provided that the following conditions are met:
 *
 * 1. Redistributions of source code must retain the above copyright notice, this
 *    list of conditions and the following disclaimer.
 *
 * 2. Redistributions in binary form must reproduce the above copyright notice,
 *    this list of conditions and the following disclaimer in the documentation
 *    and/or other materials provided with the distribution.
 *
 * THIS SOFTWARE IS PROVIDED BY THE COPYRIGHT HOLDERS AND CONTRIBUTORS "AS IS"
 * AND ANY EXPRESS OR IMPLIED WARRANTIES, INCLUDING, BUT NOT LIMITED TO, THE
 * IMPLIED WARRANTIES OF MERCHANTABILITY AND FITNESS FOR A PARTICULAR PURPOSE ARE
 * DISCLAIMED. IN NO EVENT SHALL THE COPYRIGHT HOLDER OR CONTRIBUTORS BE LIABLE
 * FOR ANY DIRECT, INDIRECT, INCIDENTAL, SPECIAL, EXEMPLARY, OR CONSEQUENTIAL
 * DAMAGES (INCLUDING, BUT NOT LIMITED TO, PROCUREMENT OF SUBSTITUTE GOODS OR
 * SERVICES; LOSS OF USE, DATA, OR PROFITS; OR BUSINESS INTERRUPTION) HOWEVER
 * CAUSED AND ON ANY THEORY OF LIABILITY, WHETHER IN CONTRACT, STRICT LIABILITY,
 * OR TORT (INCLUDING NEGLIGENCE OR OTHERWISE) ARISING IN ANY WAY OUT OF THE USE
 * OF THIS SOFTWARE, EVEN IF ADVISED OF THE POSSIBILITY OF SUCH DAMAGE.
 */
package net.runelite.client.plugins.bankmemory;

import com.google.gson.Gson;
import java.util.ArrayList;
import java.util.List;
import java.util.concurrent.Executor;
import javax.inject.Inject;
import javax.inject.Singleton;
import lombok.extern.slf4j.Slf4j;
import net.runelite.client.config.ConfigManager;

/**
 * Every account's current bank, the last looked at first, and the snapshots, the newest first. Kept in the plugin
 * settings file on this computer (ConfigManager.sharedKey: never in the copy the world keeps), written off the game's
 * thread; changes that come before a write are in it.
 */
@Slf4j
@Singleton
class BankStore
{
	static final String GROUP = "bankMemory"; // the original's: its settings' group is bankmemory
	static final String CURRENT_LIST_KEY = "currentList", SNAPSHOT_LIST_KEY = "snapshotList";

	/** A save as the settings hold it. */
	private static final class Kept
	{
		String account;
		int world;
		String saveName;
		String dateTime;
		String items;
	}

	private final Gson gson;
	private final ConfigManager configManager;
	private final Executor executor;
	private final List<BankSave> currentBanks = new ArrayList<>();
	private final List<BankSave> snapshots = new ArrayList<>();
	private boolean currentUnwritten, snapshotsUnwritten;

	@Inject
	private BankStore(Gson gson, ConfigManager configManager, java.util.concurrent.ScheduledExecutorService executor)
	{
		this(gson, configManager, (Executor) executor);
	}

	BankStore(Gson gson, ConfigManager configManager, Executor executor)
	{
		this.gson = gson;
		this.configManager = configManager;
		this.executor = executor;
		read(CURRENT_LIST_KEY, currentBanks);
		read(SNAPSHOT_LIST_KEY, snapshots);
	}

	private void read(String key, List<BankSave> into)
	{
		String json = configManager.getConfiguration(GROUP, key);
		if (json == null)
		{
			return;
		}
		try
		{
			for (Kept k : gson.fromJson(json, Kept[].class))
			{
				into.add(new BankSave(k.account, k.world, k.saveName, k.dateTime, BankSave.parseItems(k.items)));
			}
		}
		catch (RuntimeException e)
		{
			log.warn("Bank Memory: {} is not readable from here on", key, e);
		}
	}

	private String json(List<BankSave> saves)
	{
		List<Kept> kept = new ArrayList<>();
		for (BankSave s : saves)
		{
			Kept k = new Kept();
			k.account = s.getAccount();
			k.world = s.getWorld();
			k.saveName = s.getSaveName();
			k.dateTime = s.getDateTimeString();
			k.items = s.itemString();
			kept.add(k);
		}
		return gson.toJson(kept);
	}

	private void changed(boolean current)
	{
		boolean waiting = currentUnwritten || snapshotsUnwritten;
		currentUnwritten |= current;
		snapshotsUnwritten |= !current;
		if (!waiting)
		{
			executor.execute(this::write);
		}
	}

	/** What has changed since the last write, to the settings file. */
	void write()
	{
		String current, snapshot;
		synchronized (this)
		{
			current = currentUnwritten ? json(currentBanks) : null;
			snapshot = snapshotsUnwritten ? json(snapshots) : null;
			currentUnwritten = snapshotsUnwritten = false;
		}
		if (current != null)
		{
			configManager.setConfiguration(GROUP, CURRENT_LIST_KEY, current);
		}
		if (snapshot != null)
		{
			configManager.setConfiguration(GROUP, SNAPSHOT_LIST_KEY, snapshot);
		}
	}

	synchronized List<BankSave> currentBanks()
	{
		return new ArrayList<>(currentBanks);
	}

	synchronized List<BankSave> snapshots()
	{
		return new ArrayList<>(snapshots);
	}

	/** An account's current bank, or null. */
	synchronized BankSave current(String account, int world)
	{
		return currentBanks.stream().filter(s -> s.isOf(account, world)).findFirst().orElse(null);
	}

	/** The save with this id, or null when it is no more. */
	synchronized BankSave withId(long id)
	{
		for (List<BankSave> list : List.of(currentBanks, snapshots))
		{
			for (BankSave s : list)
			{
				if (s.getId() == id)
				{
					return s;
				}
			}
		}
		return null;
	}

	/** In the place of the account's last one, at the top; one that did not note its world goes too. */
	synchronized void saveCurrent(BankSave save)
	{
		currentBanks.removeIf(s -> s.isOf(save.getAccount(), save.getWorld()) || s.isOf(save.getAccount(), 0));
		currentBanks.add(0, save);
		changed(true);
	}

	/** To the top of the list; whether it was elsewhere. */
	synchronized boolean viewed(BankSave save)
	{
		if (currentBanks.indexOf(save) <= 0)
		{
			return false;
		}
		currentBanks.remove(save);
		currentBanks.add(0, save);
		changed(true);
		return true;
	}

	synchronized void saveSnapshot(String name, BankSave of)
	{
		snapshots.add(0, of.snapshot(name));
		changed(false);
	}

	synchronized void delete(long id)
	{
		if (currentBanks.removeIf(s -> s.getId() == id))
		{
			changed(true);
		}
		else if (snapshots.removeIf(s -> s.getId() == id))
		{
			changed(false);
		}
	}
}
