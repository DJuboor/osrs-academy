package core.game.node.entity.player.info.login;

import core.game.node.entity.player.Player;
import core.ServerConstants;
import core.tools.Log;
import core.tools.SystemLogger;

import java.io.*;

import static core.api.ContentAPIKt.log;

/**
 * Class used to abstract the process of loading a player save.
 * @author Ceikry
 */
public final class PlayerParser {
	/**
	 * Parses or creates the player's save file depending on whether or not it exists.
	 * @param player The player.
	 */
	public static PlayerSaveParser parse(Player player) {
		PlayerSaveParser parser = new PlayerSaveParser(player);

		try {
			parser.parse();
			return parser;
		} catch (Exception e){
			e.printStackTrace();
			return null;
		}
	}
	/**
	 * Saves the player's details to the character file at data/players/player_name.json
	 * @param player The player.
	 */
	public static void save(Player player) {
		player.setAttribute("flagged-for-save", true);
	}

	public static void saveImmediately(Player player) {
		new PlayerSaver(player).save();
	}

}