package rt4;

import org.openrs2.deob.annotation.OriginalArg;
import org.openrs2.deob.annotation.OriginalMember;
import org.openrs2.deob.annotation.Pc;

import java.awt.Font;
import java.awt.*;

public class LoadingBarAwt {
	@OriginalMember(owner = "client!tg", name = "a", descriptor = "Ljava/awt/FontMetrics;")
	public static FontMetrics fontMetrics;

	@OriginalMember(owner = "client!lj", name = "y", descriptor = "Ljava/awt/Image;")
	public static Image loadingBar;

	@OriginalMember(owner = "client!sa", name = "R", descriptor = "Ljava/awt/Font;")
	public static Font font;
	private static long connectingSince; // academy: when the bar began to say "Connecting to update server"

	@OriginalMember(owner = "client!bc", name = "a", descriptor = "(Ljava/awt/Color;ZZLclient!na;I)V")
	public static void render(@OriginalArg(0) Color color, @OriginalArg(2) boolean redraw, @OriginalArg(3) JagString text, @OriginalArg(4) int progress) {
		try {
			@Pc(6) Graphics g = GameShell.canvas.getGraphics();
			if (font == null) {
				font = new Font("Helvetica", 1, 13);
				fontMetrics = GameShell.canvas.getFontMetrics(font);
			}
			if (redraw) {
				g.setColor(Color.black);
				g.fillRect(0, 0, GameShell.canvasWidth, GameShell.canvasHeight);
			}
			if (color == null) {
				color = new Color(140, 17, 17);
			}
			try {
				if (loadingBar == null) {
					loadingBar = GameShell.canvas.createImage(304, 34);
				}
				@Pc(56) Graphics loadingBarGraphics = loadingBar.getGraphics();
				loadingBarGraphics.setColor(color);
				loadingBarGraphics.drawRect(0, 0, 303, 33);
				loadingBarGraphics.fillRect(2, 2, progress * 3, 30);
				loadingBarGraphics.setColor(Color.black);
				loadingBarGraphics.drawRect(1, 1, 301, 31);
				loadingBarGraphics.fillRect(progress * 3 + 2, 2, 300 - progress * 3, 30);
				loadingBarGraphics.setFont(font);
				loadingBarGraphics.setColor(Color.white);
				text.drawString(22, (304 - text.stringWidth(fontMetrics)) / 2, loadingBarGraphics);
				g.drawImage(loadingBar, GameShell.canvasWidth / 2 - 152, GameShell.canvasHeight / 2 + -18, null);
			} catch (@Pc(134) Exception ignored) {
				@Pc(140) int x = GameShell.canvasWidth / 2 - 152;
				@Pc(146) int y = GameShell.canvasHeight / 2 - 18;
				g.setColor(color);
				g.drawRect(x, y, 303, 33);
				g.fillRect(x + 2, y + 2, progress * 3, 30);
				g.setColor(Color.black);
				g.drawRect(x + 1, y - -1, 301, 31);
				g.fillRect(progress * 3 + x + 2, y + 2, 300 - progress * 3, 30);
				g.setFont(font);
				g.setColor(Color.white);
				text.drawString(y + 22, x + (-text.stringWidth(fontMetrics) + 304) / 2, g);
			}
			if (client.mainLoadPrimaryText != null) {
				g.setFont(font);
				g.setColor(Color.white);
				client.mainLoadPrimaryText.drawString(GameShell.canvasHeight / 2 - 26, GameShell.canvasWidth / 2 - client.mainLoadPrimaryText.stringWidth(fontMetrics) / 2, g);
			}
			// academy: a phone reaches a world on its owner's network over the tailnet only: when the world has not answered for a while, say what
			// to look at (with Tailscale off the bar stood at "Connecting to update server" and said nothing)
			if (AcademyPhone.on && text == LocalizedText.MAINLOAD30) {
				if (connectingSince == 0) {
					connectingSince = System.currentTimeMillis();
				} else if (System.currentTimeMillis() - connectingSince > 6000) {
					g.setFont(font);
					g.setColor(new Color(255, 152, 31));
					String[] hint = {"The world isn't answering.", AcademyLinks.local(GlobalJsonConfig.instance.ip_address)
						? "It is reached over Tailscale: check that Tailscale is on, on this phone." : "It may be restarting: try again in a few minutes."};
					for (int i = 0; i < hint.length; i++) {
						g.drawString(hint[i], GameShell.canvasWidth / 2 - fontMetrics.stringWidth(hint[i]) / 2, GameShell.canvasHeight / 2 + 42 + i * 18);
					}
				}
			} else {
				connectingSince = 0;
			}
		} catch (@Pc(252) Exception ignored) {
			GameShell.canvas.repaint();
		}
	}

	@OriginalMember(owner = "client!n", name = "a", descriptor = "(B)V")
	public static void clear() {
		fontMetrics = null;
		font = null;
		loadingBar = null;
	}
}
