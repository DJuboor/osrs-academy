package net.runelite.client.ui.overlay.outline;

import java.awt.Color;
import java.awt.Graphics2D;
import javax.inject.Singleton;
import net.runelite.api.Actor;

/**
 * academy: RuneLite's ModelOutlineRenderer (its width, feather and alphas), drawn by an overlay into its graphics
 * rather than straight into the frame: rt4.AcademyOutline fills the model's triangles as the software renderer last drew
 * them. An actor's first call starts its triangles being kept, so its outline shows from the next frame.
 */
@Singleton
public class ModelOutlineRenderer
{
	/** False when there is no outline to draw (off screen, HD, or this actor's first frame). */
	public boolean drawOutline(Graphics2D graphics, Actor actor, int outlineWidth, Color color, int feather)
	{
		return rt4.AcademyOutline.draw(graphics, rt4.AcademyOutline.key(actor), outlineWidth, color, feather);
	}
}
