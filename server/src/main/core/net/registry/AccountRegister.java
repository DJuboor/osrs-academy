package core.net.registry;

import core.cache.misc.buffer.ByteBufferUtils;
import core.game.system.task.Pulse;
import core.net.Constants;
import core.net.IoSession;
import core.auth.UserAccountInfo;
import core.tools.Log;
import core.tools.SystemLogger;
import core.game.world.GameWorld;
import core.net.packet.in.Login;

import java.nio.ByteBuffer;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

import static core.api.ContentAPIKt.log;

/**
 * Handles the registry of new accounts.
 * @author Vexia
 *
 */
public class AccountRegister {
	/**
	 * The pattern compiler.
	 */
	private static final Pattern PATTERN = Pattern.compile("[a-z0-9_]{1,12}");

	/**
	 * Reads the incoming opcode of an account register.
	 * @param session the session.
	 * @param opcode the opcode.
	 * @param buffer the buffer.
	 */
	public static void read(final IoSession session, int opcode, ByteBuffer buffer) {
		// academy: a name's look in the account store, and a create's RSA block and BCrypt hash, are made off the thread that
		// reads every connection, on the login checks' pool with its limit a connection and an address (LoginGuard)
		if ((opcode == 186 || opcode == 36) && !platform.accounts.LoginGuard.INSTANCE.submit(session, false, () -> {
			handle(session, opcode, buffer);
			return kotlin.Unit.INSTANCE;
		})) {
			response(session, RegistryResponse.SERVER_BUSY);
			return;
		}
		if (opcode != 186 && opcode != 36) {
			handle(session, opcode, buffer);
		}
	}

	private static void handle(final IoSession session, int opcode, ByteBuffer buffer) {
		int day,month,year,country;
		UserAccountInfo info = UserAccountInfo.createDefault();
		switch (opcode) {
			case 147://details
				day = buffer.get();
				month = buffer.get();
				year = buffer.getShort();
				country = buffer.getShort();
				response(session, RegistryResponse.SUCCESS);
				break;
			case 186://username
				final String username = ByteBufferUtils.getString(buffer).replace(" ", "_").toLowerCase().replace("|", "");
				info.setUsername(username);
				if (username.length() <= 0 || username.length() > 12) {
					response(session, RegistryResponse.INVALID_USERNAME);
					break;
				}
				if (invalidUsername(username)) {

					response(session,RegistryResponse.INVALID_USERNAME);
					break;
				}

				java.util.Set<String> gone = unavailable(username);
				if (gone.contains(username)) {
					taken(session, username, gone);
					return;
				}
				response(session, RegistryResponse.SUCCESS);
				break;
			case 36://Register details
				buffer.get(); //Useless size being written that is already written in the RSA block
				buffer = Login.openBlock(buffer).getFirst(); // academy: the world's own key (platform.accounts.LoginKey)
				if(buffer.get() != 10){ //RSA header (aka did this decrypt properly)
					log(AccountRegister.class, Log.ERR, "Decryption failed during registration :(");
					response(session, RegistryResponse.CANNOT_CREATE);
					break;
				}
				buffer.getShort(); // random data
				int revision = buffer.getShort();//revision?
				if (revision != Constants.REVISION) {
					response(session, RegistryResponse.CANNOT_CREATE);
					break;
				}
				final String name = ByteBufferUtils.getString(buffer).replace(" ", "_").toLowerCase().replace("|", "");
				buffer.getInt();
				String password = ByteBufferUtils.getString(buffer);
				info.setUsername(name);
				info.setPassword(password);
				RegistryResponse problem = passwordProblem(name, password);
				if (problem != null) {
					response(session, problem);
					break;
				}
				if (invalidUsername(name)) {
					response(session, RegistryResponse.INVALID_USERNAME);
					break;
				}
				buffer.getInt();
				buffer.getShort();
				day = buffer.get();
				month = buffer.get();
				buffer.getInt();
				year = buffer.getShort();
				country = buffer.getShort();
				buffer.getInt();
				java.util.Set<String> unavailable = unavailable(name);
				if (unavailable.contains(name)) {
					taken(session, name, unavailable);
					return;
				}
				if (platform.live.Moderation.addressBanned(session.getAddress())) { // academy: no new account from a banned address
					response(session, RegistryResponse.CANNOT_CREATE);
					break;
				}
				info.setIp(session.getAddress()); // academy: the address an account was made from, for ::alts
				String counted = platform.accounts.LoginGuard.INSTANCE.net(session.getAddress(), 32, 64); // academy: an IPv6 /64 is one address
				if (CREATES.blocked(counted)) {
					ByteBuffer limit = ByteBuffer.allocate(1);
					limit.put((byte) CREATE_LIMIT);
					reply(session, limit.flip());
					return;
				}
				if (!GameWorld.getAuthenticator().createAccountWith(info)) {
					response(session, RegistryResponse.CANNOT_CREATE);
					return;
				}
				CREATES.wrong(counted); // counted as made: Guesses keeps a rolling count per address
				platform.live.NewAccounts.made(name, session.getAddress(), "in the game client"); // academy: told to staff where world.new_account_posts is on
				GameWorld.getPulser().submit(new Pulse() {
					@Override
					public boolean pulse() {
						response(session, RegistryResponse.SUCCESS);
						return true;
					}
				});
				break;
			default:
				log(AccountRegister.class, Log.ERR, "Unhandled account registry opcode = " + opcode);
				break;
		}
	}

	/**
	 * Sends a registry response code.
	 * @param response the response.
	 */
	private static void response(IoSession session, RegistryResponse response) {
		ByteBuffer buf = ByteBuffer.allocate(100);
		buf.put((byte) response.getId());
		reply(session, buf.flip());
	}

	/** academy: a registry reply ends its connection, as the client ends it (rt4.CreateManager: a connection a request): a
	 *  connection kept open asked again and again, the per-address connection cap and the handshake sweep no limit. */
	private static void reply(IoSession session, ByteBuffer buffer) {
		session.queue(buffer);
		session.disconnect();
	}

	/**
	 * academy: accounts one address may make in a day (five: a household's or a friend's alts, not a script's). The agent layer's
	 * first-use accounts (residents, the harness) don't come through here, so they are not counted.
	 */
	public static final int CREATES_PER_DAY = 5;
	public static final platform.live.Guesses CREATES = new platform.live.Guesses(CREATES_PER_DAY, Integer.MAX_VALUE, 86_400_000L, System::currentTimeMillis);

	/** academy: the reply for a create refused by [CREATES_PER_DAY] (none of 530's codes says it; the academy client names it). */
	public static final int CREATE_LIMIT = 38;

	/** academy: the endings tried for a taken name, in order, as 2009's create screen offered (Zander2, Zander_rs, Zander07). */
	private static final String[] ENDINGS = {"2", "_rs", "07", "3", "_x", "99", "4", "_uk", "5", "_1"};

	/** academy: up to three free names like [name] (each at most 12 characters, the name cut to fit), for a taken one. */
	public static java.util.List<String> suggestions(String name, java.util.function.Predicate<String> free) {
		java.util.List<String> out = new java.util.ArrayList<>();
		for (String s : candidates(name)) {
			if (!free.test(s)) {
				continue;
			}
			out.add(s);
			if (out.size() == 3) {
				break;
			}
		}
		return out;
	}

	/** academy: every name [suggestions] may offer for [name], in its order. */
	private static java.util.List<String> candidates(String name) {
		java.util.List<String> out = new java.util.ArrayList<>();
		for (String end : ENDINGS) {
			String base = name.length() + end.length() > 12 ? name.substring(0, 12 - end.length()) : name;
			while (base.endsWith("_")) {
				base = base.substring(0, base.length() - 1);
			}
			String s = base + end;
			if (base.isEmpty() || invalidUsername(s) || out.contains(s)) {
				continue;
			}
			out.add(s);
		}
		return out;
	}

	/** academy: which of [name] and its [candidates] can't be made, in one look at the account store. */
	private static java.util.Set<String> unavailable(String name) {
		java.util.List<String> names = candidates(name);
		names.add(0, name);
		return GameWorld.getAuthenticator().unavailableOf(names);
	}

	/** academy: 530's "not available, try one of these": 21, the count, each name as base37 (rt4.CreateManager reads it). */
	public static ByteBuffer nameTaken(java.util.List<String> names) {
		ByteBuffer buf = ByteBuffer.allocate(2 + 8 * names.size());
		buf.put((byte) 21);
		buf.put((byte) names.size());
		for (String n : names) {
			buf.putLong(core.tools.StringUtils.stringToLong(n));
		}
		return buf.flip();
	}

	/**
	 * academy: the longest password. A login's RSA block is opened only at 120 bytes or fewer (Login.openBlock) and holds 35
	 * bytes besides the password and the client's build stamp (the check byte, four seeds, the name, "mobile", three
	 * string ends): a stamp of 18 ("123456789abc-dirty") leaves 67. The create block leaves 77, bcrypt hashes 72 bytes.
	 * rt4.AcademyLogin.PASSWORD_MAX and web/serve.py's PASSWORD_MAX are the same number.
	 */
	public static final int PASSWORD_MAX = 50;

	/** academy: printable ASCII (a string in the block is a byte a character), spaces inside but not at either end. */
	private static final Pattern PASSWORD = Pattern.compile("[!-~]([ -~]*[!-~])?");

	/**
	 * academy: the password rules: 5 to [PASSWORD_MAX] characters, letters, numbers, symbols and spaces inside, not the name;
	 * null when it passes. Case counts, as it always has (bcrypt of the password as typed). Only a new password is held to
	 * this: a login checks whatever it is sent against the hash.
	 */
	public static RegistryResponse passwordProblem(String name, String password) {
		if (password.length() < 5 || password.length() > PASSWORD_MAX) {
			return RegistryResponse.INVALID_PASS_LENGTH;
		}
		if (!PASSWORD.matcher(password).matches()) {
			return RegistryResponse.INVALID_PASS;
		}
		String plain = name.toLowerCase().replace("_", "").replace(" ", "");
		if (password.toLowerCase().replace("_", "").replace(" ", "").equals(plain)) {
			return RegistryResponse.PASS_SIMILAR_TO_USER;
		}
		return null;
	}

	/** academy: a taken name's answer: suggestions when there are any, else 530's bare "not available". */
	private static void taken(IoSession session, String name, java.util.Set<String> unavailable) {
		java.util.List<String> names = suggestions(name, n -> !unavailable.contains(n));
		if (names.isEmpty()) {
			response(session, RegistryResponse.NOT_AVAILBLE_USER);
		} else {
			reply(session, nameTaken(names));
		}
	}

	/**
	 * Checks if a username is valid.
	 * @return {@code True} if so.
	 */
	public static boolean invalidUsername(final String username) {
		Matcher matcher = PATTERN.matcher(username);
		// academy: nor a name the chat filter would star out, nor one of the RL environment's
		return !matcher.matches() || platform.live.ChatFilter.hits(username) || reserved(username);
	}

	/**
	 * academy: whether [name] is one of the RL environment's own characters' (rl_: platform.rl.Env's and the Group Finder's
	 * RL members): nobody registers one, and none logs in but through the environment.
	 */
	public static boolean reserved(final String name) {
		return name != null && name.trim().toLowerCase().replace(' ', '_').startsWith("rl_");
	}
}
