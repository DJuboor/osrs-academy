package core.game.system;

import core.game.node.entity.player.Player;

import java.text.ParseException;
import java.text.SimpleDateFormat;
import java.util.*;

/**
 * Holds the system configurations from the database.
 * @author Vexia
 *
 */
public class SystemConfig {

	/**
	 * The system-object configurations.
	 */
	private final Map<String, Object> configs = new HashMap<>();

	/**
	 * The list of beta user names.
	 */
	private final List<String> betaUsers = new ArrayList<>(20);

	/**
	 * Constructs a new {@Code SystemConfig} {@Code Object}
	 */
	public SystemConfig() {
	}

	/**
	 * Parses system configurations from the SQL database.
	 */
	public void parse() {
	}

	/**
	 * Checks if the player passes the system configuration validation.
	 * @param player The player.
	 * @return {@code True} if successfull.
	 */
	public boolean validLogin(Player player) {
		return true;
	}
	
	/**
	 * Checks if double experience is active.
	 * @return {@code True} if active.
	 */
	public boolean isDoubleExp() {
		Date date = getConfig("dxp", null);
		if (date == null) {
			return false;
		}
		return date.after(platform.clock.GameClock.date()); // academy: game clock
	}

	/**
	 * Splits the data into an array list using a regex.
	 * @param data the data.
	 * @param regex the regex to split.
	 * @return the list of data.
	 */
	public List<String> split(String data, String regex) {
		if (!data.contains(regex)) {
			List<String> split = new ArrayList<>(20);
			split.add(data);
			return split;
		}
		List<String> split = new ArrayList<>(20);
		String[] tokens = data.trim().split(regex);
		for (String s : tokens) {
			split.add(s);
		}
		return split;
	}

	/**
	 * Gets an attribute.
	 * @param key The attribute name.
	 * @return The attribute value.
	 */
	@SuppressWarnings("unchecked")
	public <T> T getConfig(String key) {
		if (!configs.containsKey(key)) {
			return null;
		}
		return (T) configs.get(key);
	}

	/**
	 * Gets an attribute.
	 * @param string The attribute name.
	 * @param fail The value to return if the attribute is null.
	 * @return The attribute value, or the fail argument when null.
	 */
	@SuppressWarnings("unchecked")
	public <T> T getConfig(String string, T fail) {
		Object object = configs.get(string);
		if (object != null) {
			return (T) object;
		}
		return fail;
	}

	/**
	 * Gets the configs.
	 * @return the configs.
	 */
	public Map<String, Object> getConfigs() {
		return configs;
	}

	/**
	 * Gets the betaUsers.
	 * @return the betaUsers.
	 */
	public List<String> getBetaUsers() {
		return betaUsers;
	}

}
