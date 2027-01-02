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
	/** Each list as this client last read or wrote it: another that differs is a second client's, whose saves are taken in. */
	private String currentSeen, snapshotsSeen;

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
		currentSeen = read(CURRENT_LIST_KEY, currentBanks);
		snapshotsSeen = read(SNAPSHOT_LIST_KEY, snapshots);
	}

	private String read(String key, List<BankSave> into)
	{
		String json = configManager.getConfiguration(GROUP, key);
		if (json == null)
		{
			return null;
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
			configManager.setConfiguration(GROUP, "unread_" + key, json); // kept aside: a new list takes its place
		}
		return json;
	}

	/** What a second client has saved since [seen]: its saves that were not there then, and are not here. */
	private void takeIn(String key, String seen, List<BankSave> into)
	{
		String now = configManager.getConfiguration(GROUP, key);
		if (now == null || now.equals(seen))
		{
			return;
		}
		List<BankSave> theirs = new ArrayList<>(), then = new ArrayList<>();
		read(key, theirs);
		try
		{
			for (Kept k : seen == null ? new Kept[0] : gson.fromJson(seen, Kept[].class))
			{
				then.add(new BankSave(k.account, k.world, k.saveName, k.dateTime, BankSave.parseItems(k.items)));
			}
		}
		catch (RuntimeException e)
		{
			log.warn("Bank Memory: {} was not readable", key, e);
		}
		for (BankSave s : theirs)
		{
			if (then.stream().anyMatch(t -> same(t, s)) || into.stream().anyMatch(t -> same(t, s)))
			{
				continue;
			}
			if (s.getSaveName() == null)
			{
				BankSave mine = into.stream().filter(t -> t.isOf(s.getAccount(), s.getWorld())).findFirst().orElse(null);
				if (mine != null && then.stream().noneMatch(t -> same(t, mine)))
				{
					continue; // this client has seen that bank since too
				}
				into.remove(mine);
			}
			into.add(s);
		}
	}

	private static boolean same(BankSave a, BankSave b)
	{
		return a.isOf(b.getAccount(), b.getWorld()) && java.util.Objects.equals(a.getSaveName(), b.getSaveName())
			&& java.util.Objects.equals(a.getDateTimeString(), b.getDateTimeString()) && a.getItemData().equals(b.getItemData());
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
			if (!currentUnwritten && !snapshotsUnwritten)
			{
				return;
			}
		}
		configManager.flush();
		synchronized (this)
		{
			if (currentUnwritten)
			{
				takeIn(CURRENT_LIST_KEY, currentSeen, currentBanks);
			}
			if (snapshotsUnwritten)
			{
				takeIn(SNAPSHOT_LIST_KEY, snapshotsSeen, snapshots);
			}
			current = currentUnwritten ? json(currentBanks) : null;
			snapshot = snapshotsUnwritten ? json(snapshots) : null;
			currentSeen = current != null ? current : currentSeen;
			snapshotsSeen = snapshot != null ? snapshot : snapshotsSeen;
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
