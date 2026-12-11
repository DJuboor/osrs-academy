package rt4;

/**
 * academy: the public chat this client's filter hid, which the world held back (server ChatFilter) and sends once the
 * filter shows it: a game message MARK age:icon:name37:text, put in the chat box where it would have been had it come
 * when said (Chat.insert), as the 530 client kept hidden lines and showed them when the filter changed. The overhead
 * text is not replayed: it was a moment's.
 */
public final class AcademyChatReplay {
	/** The server's ChatFilter.MARK. */
	static final String MARK = "\u0001pub:";

	private AcademyChatReplay() {
	}

	/** Whether [message] was a replayed line, then placed in the chat box. */
	static boolean replayed(JagString message) {
		long now = System.currentTimeMillis(); // before the decoding: the line's age counts from its arrival
		String s = message.toString();
		if (!s.startsWith(MARK)) {
			return false;
		}
		String[] parts = s.substring(MARK.length()).split(":", 4);
		if (parts.length < 4) {
			return true;
		}
		try {
			long age = Long.parseLong(parts[0]);
			int icon = Integer.parseInt(parts[1]);
			JagString name = JagString.concatenate(new JagString[]{AcademyNameIcons.tag(icon), Base37.decode37(Long.parseLong(parts[2])).toTitleCase()});
			Chat.insert(2, Font.escape(JagString.parse(parts[3]).encodeMessage()), name, now - age); // as Protocol's public chat: type 2 behind the name icon
		} catch (NumberFormatException e) {
			// a malformed line is dropped
		}
		return true;
	}
}
