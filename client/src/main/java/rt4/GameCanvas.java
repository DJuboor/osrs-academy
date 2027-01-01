package rt4;

import org.openrs2.deob.annotation.OriginalArg;
import org.openrs2.deob.annotation.OriginalClass;
import org.openrs2.deob.annotation.OriginalMember;

import java.awt.Component;
import java.awt.*;

@OriginalClass("client!tm")
public final class GameCanvas extends Canvas {

	@OriginalMember(owner = "client!tm", name = "m", descriptor = "Ljava/awt/Component;")
	private final Component component;

	@OriginalMember(owner = "client!tm", name = "<init>", descriptor = "(Ljava/awt/Component;)V")
	public GameCanvas(@OriginalArg(0) Component component, GraphicsConfiguration madeWith) {
		this.component = component;
		this.madeWith = madeWith;
		setBackground(java.awt.Color.black); // academy: its own, not the frame's (ClientUI)
	}

	/** academy: what its window is made with, where HD needs another than the frame's (GlRenderer.canvasConfig); else null. */
	private final GraphicsConfiguration madeWith;

	@Override
	public GraphicsConfiguration getGraphicsConfiguration() {
		return madeWith != null ? madeWith : super.getGraphicsConfiguration();
	}

	/** academy: Stretched Mode: the game sizes its canvas in its own pixels; on screen it is the stretched size. */
	@Override
	public void setSize(int width, int height) {
		super.setSize(AcademyStretch.shownW(width), AcademyStretch.shownH(height));
	}

	/** academy: Stretched Mode: what software mode draws through this is enlarged to the canvas on screen. */
	@Override
	public Graphics getGraphics() {
		return AcademyStretch.graphics(super.getGraphics());
	}

	@OriginalMember(owner = "client!tm", name = "update", descriptor = "(Ljava/awt/Graphics;)V")
	@Override
	public final void update(@OriginalArg(0) Graphics graphics) {
		this.component.update(graphics);
	}

	@OriginalMember(owner = "client!tm", name = "paint", descriptor = "(Ljava/awt/Graphics;)V")
	@Override
	public final void paint(@OriginalArg(0) Graphics graphics) {
		this.component.paint(graphics);
	}
}
