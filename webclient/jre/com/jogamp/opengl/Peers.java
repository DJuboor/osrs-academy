package com.jogamp.opengl;

import java.lang.ref.Reference;
import java.lang.ref.ReferenceQueue;
import java.lang.ref.WeakReference;
import java.util.HashSet;
import java.util.Set;
import rt4.GlCleaner;

/** What the client's finalizers do on the desktop (a browser runs none): a sprite, texture or model that nothing holds any more gives
 * back what it had on the card. tools/Port calls these where such a class notes the name of what it was given. */
public final class Peers {
	private static final class Peer extends WeakReference<Object> {
		final int kind, id, context = GlCleaner.contextId;

		Peer(Object o, int kind, int id) {
			super(o, GONE);
			this.kind = kind;
			this.id = id;
		}
	}

	private static final ReferenceQueue<Object> GONE = new ReferenceQueue<>();
	private static final Set<Peer> held = new HashSet<>();

	private static void own(Object o, int kind, int id) {
		if (id != -1) {
			held.add(new Peer(o, kind, id));
		}
	}

	public static void textureId(Object o, int id) {
		own(o, 0, id);
	}

	public static void displayListId(Object o, int id) {
		own(o, 1, id);
	}

	public static void id(Object o, int id) {
		own(o, 2, id);
	}

	static void free() {
		for (Reference<?> r; (r = GONE.poll()) != null; ) {
			Peer p = (Peer) r;
			held.remove(p);
			if (p.context == GlCleaner.contextId) {
				if (p.kind == 0) {
					Web.deleteTexture(p.id);
				} else if (p.kind == 1) {
					Web.deleteList(p.id, 1);
				} else {
					Web.deleteBuffer(p.id);
				}
			}
		}
	}
}
