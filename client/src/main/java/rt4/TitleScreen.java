package rt4;

import org.openrs2.deob.annotation.OriginalArg;
import org.openrs2.deob.annotation.OriginalMember;
import org.openrs2.deob.annotation.Pc;

public class TitleScreen {
	@OriginalMember(owner = "client!cb", name = "cb", descriptor = "Lclient!na;")
	public static final JagString TITLEBG = JagString.parse("titlebg");
	@OriginalMember(owner = "client!nb", name = "m", descriptor = "Lclient!na;")
	public static final JagString LOGO = JagString.parse("logo");

	@OriginalMember(owner = "client!bh", name = "M", descriptor = "Z")
	public static boolean loaded;
	@OriginalMember(owner = "client!gd", name = "n", descriptor = "Lclient!qf;")
	public static Sprite titleBg;
	@OriginalMember(owner = "client!tk", name = "o", descriptor = "Lclient!ok;")
	public static IndexedSprite logo;
	@OriginalMember(owner = "client!vf", name = "m", descriptor = "I")
	public static int bgId = -1;
	@OriginalMember(owner = "client!kk", name = "g", descriptor = "I")
	public static int logoId = -1;

	@OriginalMember(owner = "client!oi", name = "a", descriptor = "(Lclient!ve;B)V")
	public static void load(@OriginalArg(0) Js5 archive) {
		if (loaded) {
			return;
		}

		if (GlRenderer.enabled) {
			GlRaster.clear();
		} else {
			SoftwareRaster.clear();
		}

		titleBg = SpriteLoader.loadSpriteAutoDetect(archive, bgId);
		logo = SpriteLoader.loadIndexedSpriteAutoDetect(logoId, archive);
		AcademySeason.await(); // academy: a holiday's own background from the first picture on
		draw();
		loaded = true;
	}

	private static int drawnWidth, drawnHeight;

	/** academy: whether the canvas has another size than the picture was last drawn for. */
	static boolean stale() {
		return drawnWidth != GameShell.canvasWidth || drawnHeight != GameShell.canvasHeight;
	}

	/** academy: the background over the whole canvas and the logo, both where the login screen (AcademyLogin) has them. */
	static void draw() {
		int cw = drawnWidth = GameShell.canvasWidth, ch = drawnHeight = GameShell.canvasHeight;
		int width = Math.max(cw, ch * AcademyLogin.W / AcademyLogin.H), height = width * AcademyLogin.H / AcademyLogin.W;
		SoftwareSprite season = GlRenderer.enabled ? null : AcademySeason.background(null);
		(season != null ? season : titleBg).renderResized((cw - width) / 2, (ch - height) / 2, width, height);
		logo.renderTransparent(cw / 2 - logo.width / 2, Math.max(0, ch / 2 - AcademyLogin.H / 2) + 18);
	}

	@OriginalMember(owner = "client!je", name = "f", descriptor = "(B)V")
	public static void clear() {
		if (loaded) {
			logo = null;
			loaded = false;
			titleBg = null;
		}
	}

	@OriginalMember(owner = "client!nd", name = "a", descriptor = "(ILclient!ve;)V")
	public static void init(@OriginalArg(1) Js5 archive) {
		bgId = archive.getGroupId(TITLEBG);
		logoId = archive.getGroupId(LOGO);
	}

	@OriginalMember(owner = "client!lk", name = "a", descriptor = "(ILclient!ve;)I")
	public static int getReady(@OriginalArg(1) Js5 archive) {
		@Pc(1) int ready = 0;
		if (archive.isFileReady(bgId)) {
			ready++;
		}
		if (archive.isFileReady(logoId)) {
			ready++;
		}
		return ready;
	}

	@OriginalMember(owner = "client!ia", name = "a", descriptor = "(I)I")
	public static int getTotal() {
		return 2;
	}
}
