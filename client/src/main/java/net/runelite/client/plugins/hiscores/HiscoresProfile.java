package net.runelite.client.plugins.hiscores;

import com.google.gson.Gson;
import java.net.URLEncoder;
import java.nio.charset.StandardCharsets;
import java.util.Collections;
import java.util.List;
import java.util.Locale;

/**
 * A character's hiscores page as the world says it (GET /api/hiscores/player?name=, platform.live.Profiles on the
 * server, the website's player page too): every skill with its rank, account value with its top slots, boss kill
 * counts, the collection log and the quest speedruns. Gson fills the fields by their JSON names.
 */
final class HiscoresProfile
{
	static final class Skill
	{
		String skill;
		int level;
		long xp;
		Integer rank;
	}

	static final class Item
	{
		int id;
		String name;
		int count;
		long value;
	}

	static final class Wealth
	{
		long value, exchange;
		Integer rank;
		List<Item> top, worn, bank;
		boolean bankPrivate;
	}

	static final class Kill
	{
		String boss;
		int count;
	}

	static final class Category
	{
		String tab, name;
		int have, of;
		List<Item> items;
	}

	static final class Log
	{
		int have, of;
		List<Category> categories;
	}

	static final class Run
	{
		String quest;
		int ticks;
		Integer rank, of;
	}

	String name, who;
	Integer combat, questPoints;
	int ai;
	int tickMs = 600;
	List<Skill> skills = Collections.emptyList();
	Wealth wealth = new Wealth();
	List<Kill> kills = Collections.emptyList();
	Log log = new Log();
	List<Run> speedruns = Collections.emptyList();

	static HiscoresProfile parse(Gson gson, String json)
	{
		return gson.fromJson(json, HiscoresProfile.class);
	}

	/** The world's route for [name]'s page, under [agentUrl] (the client's configured world URL). */
	static String url(String agentUrl, String name)
	{
		return agentUrl + "/api/hiscores/player?name=" + URLEncoder.encode(name.trim(), StandardCharsets.UTF_8);
	}

	/** A name as the game shows it: words capitalised, underscores as spaces. */
	static String shown(String name)
	{
		StringBuilder out = new StringBuilder();
		boolean start = true;
		for (char c : name.replace('_', ' ').toCharArray())
		{
			out.append(start ? Character.toUpperCase(c) : c);
			start = c == ' ';
		}
		return out.toString();
	}

	/** A run's time as the boards write it: m:ss.t at the world's tick. */
	String time(int ticks)
	{
		long tenths = (long) ticks * tickMs / 100;
		return String.format(Locale.ROOT, "%d:%02d.%d", tenths / 600, tenths / 10 % 60, tenths % 10);
	}
}
