package rt4;

/**
 * academy: a player's look sent as a patch of the look this client holds for it (server UpdateMasks.lookPatch), for a
 * client that said at login it takes them (AcademyLogin.CAPABILITIES): where the look's size goes, a 0 (no look has
 * size 0), then how many of the held look's bytes stay at its start, how many after them are dropped, how many are
 * put in their place, and those bytes; the held look's end stays after them. A gear swap is a few bytes, not the
 * whole look.
 */
public final class AcademyLook {
	private AcademyLook() {
	}

	/** The look [in] patches [held] into (the patch read from [in], after its 0). */
	static byte[] patch(Buffer held, Buffer in) {
		int start = in.g1();
		int dropped = in.g1();
		int put = in.g1();
		byte[] base = held == null ? new byte[0] : held.data;
		int end = Math.max(0, base.length - start - dropped);
		byte[] look = new byte[start + put + end];
		System.arraycopy(base, 0, look, 0, Math.min(start, base.length));
		for (int i = 0; i < put; i++) {
			look[start + i] = in.data[in.offset++];
		}
		System.arraycopy(base, base.length - end, look, start + put, end);
		return look;
	}
}
