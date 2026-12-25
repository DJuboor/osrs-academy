package core.game.system;

import core.api.PersistWorld;
import core.api.ShutdownListener;
import core.game.node.entity.player.Player;
import core.Server;
import core.ServerConstants;
import core.ServerStore;
import core.game.bots.AIRepository;
import core.game.node.entity.player.info.PlayerMonitor;
import core.tools.Log;
import core.tools.SystemLogger;
import core.game.world.GameWorld;
import core.game.world.repository.Repository;

import java.io.File;
import java.util.Iterator;

import static core.api.ContentAPIKt.log;

/**
 * Handles the terminating of the system.
 * @author Emperor
 * 
 */
public final class SystemTermination {

	/**
	 * Constructs a new {@code SystemTermination} {@code Object}.
	 */
	protected SystemTermination() {
		/*
		 * empty.
		 */
	}

	/**
	 * Terminates the system safely.
	 */
	public void terminate() {
		log(this.getClass(), Log.INFO, "Initializing termination sequence - do not shutdown!");
		// academy: what the AIs were doing is kept for the next boot, and their parked calls answered, before the players go
		try { platform.agent.Restart.stopping(); } catch (Throwable e) { e.printStackTrace(); }
		try {
			log(this.getClass(), Log.INFO, "Shutting down networking...");
			Server.setRunning(false);
			log(this.getClass(), Log.INFO, "Stopping all bots...");
			AIRepository.clearAllBots();
			Server.getReactor().terminate();
			if (Server.getWebSocketServer() != null) {
				Server.getWebSocketServer().stop(1000, "Server shutting down");
				Server.setWebSocketServer(null);
			}
			log(this.getClass(), Log.INFO, "Stopping all pulses...");
			GameWorld.getMajorUpdateWorker().stop();
			Thread.interrupted(); // a warned stop runs here on the tick thread stop() just interrupted, which fails the saves below
			for (Iterator<Player> it = Repository.getPlayers().iterator(); it.hasNext();) {
				try {
					Player p = it.next();
					if (p != null && !p.isArtificial()) { // Should never be null.
						p.getDetails().save();
						p.clear();
					}
				} catch (Exception e) {
					e.printStackTrace();
				}
			}
			GameWorld.getShutdownListeners().forEach(ShutdownListener::shutdown);
			PlayerMonitor.flushRemainingEventsImmediately();
			if(ServerConstants.DATA_PATH != null)
				save(ServerConstants.DATA_PATH);
		} catch (Throwable e) {
			e.printStackTrace();
		}
		saveWorld();
		log(this.getClass(), Log.INFO, "Server successfully terminated!");
		platform.live.Update.setSaved(true); // academy: the ship's restart waits for this (GET /api/update)
	}

	/**
	 * Saves the world's stores (the server store's daily limits, graves, NPC stocks) whatever failed before, each on
	 * its own so one that fails stops none of the others; the server store last, as the others write into it.
	 */
	private void saveWorld() {
		if (platform.relay.Crossing.handed) return; // academy: it is the next server's
		ServerStore s = null;
		for (PersistWorld wld : GameWorld.getWorldPersists()) {
			if (wld instanceof ServerStore)
				s = (ServerStore) wld;
			else
				saveStore(wld);
		}
		if (s != null)
			saveStore(s);
	}

	private void saveStore(PersistWorld store) {
		try {
			store.save();
		} catch (Throwable e) {
			log(this.getClass(), Log.ERR, "Saving " + store.getClass().getSimpleName() + " at shutdown failed: " + e);
			e.printStackTrace();
		}
	}

	/**
	 * Saves all system data on the directory.
	 * @param directory The base directory.
	 */
	public void save(String directory) {
		File file = new File(directory);
		log(this.getClass(), Log.INFO, "Saving data [dir="+ file.getAbsolutePath() + "]...");
		if (!file.isDirectory()) {
			file.mkdirs();
		}
		Server.getReactor().terminate();
		long start = System.currentTimeMillis();
		while(!Repository.getDisconnectionQueue().isEmpty() && System.currentTimeMillis() - start < 5000L){
			Repository.getDisconnectionQueue().update();
			try {
				Thread.sleep(100);
			} catch (Exception ignored) {}
		}
		Repository.getDisconnectionQueue().update();
		Repository.getDisconnectionQueue().clear();
		// academy: update() hands each logout's save to a saving thread; the process waits for them, or exits with the
		// files from the last autosave (a quest speedrun gone after a restart, with what the character did since)
		start = System.currentTimeMillis();
		while (!Repository.getDisconnectionQueue().getPendingSaves().isEmpty() && System.currentTimeMillis() - start < 15000L) {
			try {
				Thread.sleep(50);
			} catch (Exception ignored) {}
		}
	}
}
