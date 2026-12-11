package rt4;

/**
 * academy: the hint arrows (the yellow arrows over an NPC, a player or a tile) drawn over the RuneLite overlays. 530 drew
 * them with the scene, so a plugin's overlay over the scene (Fishing's spot icon) covered the arrow a tutorial step
 * points with. While the scene is drawn they are kept, and drawn once the scene's overlays are (AcademyRuneLite.drawScene),
 * in the scene's clip; a frame without that pass drops them once and draws them with the scene from then on. The
 * tutorial's arrow at the tab stones is drawn again over the overlays over the interfaces ([drawTabArrow]).
 */
public final class AcademyHintArrows {
	private static final int MAX = 16;
	private static final Sprite[] sprites = new Sprite[MAX];
	private static final int[] xs = new int[MAX], ys = new int[MAX];
	private static final int[] clip = new int[4];
	private static int count;
	/** The scene's overlays were drawn last frame, so the arrows wait for them. */
	private static boolean overlayPass;

	/** The scene is about to be drawn: arrows still kept were never drawn, so the overlay pass is not there. */
	public static void sceneStart() {
		if (count > 0) {
			overlayPass = false;
			clear();
		}
	}

	/** In place of [sprite]'s render at (x, y) while the scene is drawn. */
	public static void render(Sprite sprite, int x, int y) {
		if (!overlayPass || count == MAX) {
			sprite.render(x, y);
			return;
		}
		if (count == 0) {
			saveClip(clip);
		}
		sprites[count] = sprite;
		xs[count] = x;
		ys[count] = y;
		count++;
	}

	/** After the scene's overlays: the kept arrows, over them. */
	public static void drawKept() {
		overlayPass = true;
		if (count == 0) {
			return;
		}
		int[] outer = new int[4];
		saveClip(outer);
		setClip(clip);
		for (int i = 0; i < count; i++) {
			sprites[i].render(xs[i], ys[i]);
		}
		setClip(outer);
		clear();
	}

	private static final int RESIZABLE = 746, TAB_ARROW = 108;

	/**
	 * After the overlays over the interfaces: 746's tutorial arrow at the tab stones (a model its tab script shows while
	 * a tab flashes) drawn again, over them. It points from where RuneLite's Status Bars sit, which covered it.
	 */
	public static void drawTabArrow() {
		Component[] all = InterfaceList.topLevelInterface == RESIZABLE ? InterfaceList.components[RESIZABLE] : null;
		Component arrow = all == null || all.length <= TAB_ARROW ? null : all[TAB_ARROW];
		if (arrow == null || arrow.type != 6 || arrow.rectangleLoop != client.loop || InterfaceList.isHidden(arrow)) {
			return;
		}
		Cs1ScriptRunner.renderComponent(0, 0, 0, new Component[] {arrow}, GameShell.canvasWidth, arrow.overlayer, 0, GameShell.canvasHeight, arrow.rectangle);
	}

	private static void clear() {
		for (int i = 0; i < count; i++) {
			sprites[i] = null;
		}
		count = 0;
	}

	private static void saveClip(int[] c) {
		if (GlRenderer.enabled) {
			c[0] = GlRaster.clipLeft;
			c[1] = GlRaster.clipTop;
			c[2] = GlRaster.clipRight;
			c[3] = GlRaster.clipBottom;
		} else {
			SoftwareRaster.saveClip(c);
		}
	}

	private static void setClip(int[] c) {
		if (GlRenderer.enabled) {
			GlRaster.setClip(c[0], c[1], c[2], c[3]);
		} else {
			SoftwareRaster.restoreClip(c);
		}
	}

	private AcademyHintArrows() {
	}
}
