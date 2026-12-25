package net.runelite.client.plugins.updates;

import com.google.gson.Gson;
import java.io.IOException;
import java.io.Reader;
import java.net.HttpURLConnection;
import java.net.URL;
import java.text.SimpleDateFormat;
import java.util.ArrayList;
import java.util.Date;
import java.util.List;
import java.util.Locale;
import rt4.AcademyHttp;
import rt4.AcademySession;
import rt4.GlobalJsonConfig;

/**
 * academy: the world's last updates, newest first (the server's platform.live.Updates): in the game with which of them shipped
 * since this player last logged in, at the login screen the same list with nothing marked.
 */
final class UpdateList
{
	static final class Update
	{
		long time;
		String version, title;
		List<String> notes = new ArrayList<>();
		@com.google.gson.annotations.SerializedName("new")
		boolean fresh;

		/** "Dec 25, 3:27 PM, v222": when, here, and the version where the world kept it. */
		String when()
		{
			String at = time <= 0 ? "" : new SimpleDateFormat("MMM d, h:mm a", Locale.ENGLISH).format(new Date(time));
			return version == null || version.isEmpty() ? at : at.isEmpty() ? "v" + version : at + ", v" + version;
		}
	}

	private static final class Answer
	{
		List<Update> updates;
	}

	private UpdateList()
	{
	}

	static List<Update> parse(Reader in)
	{
		Answer a = new Gson().fromJson(in, Answer.class);
		return a == null || a.updates == null ? new ArrayList<>() : a.updates;
	}

	/** Asks the world, for the player [name] (null: at the login screen); not on the game's or the panel's thread. */
	static List<Update> read(String name) throws IOException
	{
		String own = name == null || AcademySession.key() == null ? null : "/api/player/updates?name=" + java.net.URLEncoder.encode(name, "UTF-8");
		if (own != null)
		{
			try
			{
				return get(own);
			}
			catch (IOException e)
			{
				// a key the world no longer holds: the list all the same, with nothing marked
			}
		}
		return get("/api/client/updates");
	}

	private static List<Update> get(String path) throws IOException
	{
		HttpURLConnection c = (HttpURLConnection) new URL(GlobalJsonConfig.agentUrl() + path).openConnection();
		c.setConnectTimeout(5000);
		c.setReadTimeout(10000);
		AcademySession.sign(c);
		if (c.getResponseCode() != 200)
		{
			throw new IOException("HTTP " + c.getResponseCode());
		}
		try (Reader r = new java.io.InputStreamReader(AcademyHttp.capped(c.getInputStream()), java.nio.charset.StandardCharsets.UTF_8))
		{
			return parse(r);
		}
	}
}
