import java.awt.BasicStroke;
import java.awt.Color;
import java.awt.Graphics2D;
import java.awt.RadialGradientPaint;
import java.awt.RenderingHints;
import java.awt.geom.Path2D;
import java.awt.image.BufferedImage;
import java.io.File;
import javax.imageio.ImageIO;

/**
 * The app's icon, drawn: the desktop client's window icon (saradomin.png: a four-pointed gold star, white-edged) as
 * shapes, large on the interface's dark stone, edge to edge. Icon out.png: 1024 pixels
 */
public final class Icon {
	private static final int S = 1024;

	public static void main(String[] args) throws Exception {
		BufferedImage art = new BufferedImage(S, S, BufferedImage.TYPE_INT_RGB);
		Graphics2D g = art.createGraphics();
		g.setRenderingHint(RenderingHints.KEY_ANTIALIASING, RenderingHints.VALUE_ANTIALIAS_ON);
		g.setPaint(new RadialGradientPaint(S / 2f, S * 0.46f, S * 0.75f, new float[] {0f, 0.55f, 1f}, new Color[] {new Color(0x5a4c38), new Color(0x33291d), new Color(0x17130d)}));
		g.fillRect(0, 0, S, S);
		double c = S / 2.0, tip = S * 0.39, waist = S * 0.105;
		double[][] tips = {{0, -tip}, {tip, 0}, {0, tip}, {-tip, 0}}; // up, right, down, left
		double[][] waists = {{waist, -waist}, {waist, waist}, {-waist, waist}, {-waist, -waist}}; // between them, clockwise
		Path2D outline = new Path2D.Double();
		for (int i = 0; i < 4; i++) {
			if (i == 0) {
				outline.moveTo(c + tips[i][0], c + tips[i][1]);
			} else {
				outline.lineTo(c + tips[i][0], c + tips[i][1]);
			}
			outline.lineTo(c + waists[i][0], c + waists[i][1]);
		}
		outline.closePath();
		g.setStroke(new BasicStroke(S * 0.075f, BasicStroke.CAP_ROUND, BasicStroke.JOIN_ROUND));
		g.setColor(new Color(0, 0, 0, 90)); // its shadow on the stone
		g.translate(0, S * 0.012);
		g.draw(outline);
		g.translate(0, -S * 0.012);
		g.setColor(new Color(0x2a2218));
		g.draw(outline);
		g.setStroke(new BasicStroke(S * 0.05f, BasicStroke.CAP_ROUND, BasicStroke.JOIN_ROUND));
		g.setColor(new Color(0xfbf7e6));
		g.draw(outline);
		// eight facets: each point's two sides, lit from the upper left
		Color[] gold = {new Color(0xfff27a), new Color(0xf2cf2e), new Color(0xd6a81c), new Color(0xb5850f)};
		for (int i = 0; i < 4; i++) {
			for (int side = 0; side < 2; side++) {
				double[] w = waists[side == 0 ? (i + 3) % 4 : i]; // the waist before the point, then the one after
				Path2D facet = new Path2D.Double();
				facet.moveTo(c, c);
				facet.lineTo(c + tips[i][0], c + tips[i][1]);
				facet.lineTo(c + w[0], c + w[1]);
				facet.closePath();
				double nx = (tips[i][0] + w[0]) / 2, ny = (tips[i][1] + w[1]) / 2, lit = -(nx + ny) / Math.hypot(nx, ny); // 1.41 facing the light
				g.setColor(gold[lit > 0.9 ? 0 : lit > 0 ? 1 : lit > -0.9 ? 2 : 3]);
				g.fill(facet);
			}
		}
		g.dispose();
		ImageIO.write(art, "png", new File(args[0]));
	}
}
