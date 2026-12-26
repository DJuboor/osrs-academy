package net.runelite.client.ui.laf;

import java.awt.Color;
import java.awt.Graphics2D;
import java.awt.image.BufferedImage;
import java.io.InputStream;
import java.io.InputStreamReader;
import java.nio.charset.StandardCharsets;
import java.util.Properties;
import java.util.regex.Matcher;
import java.util.regex.Pattern;
import javax.swing.JButton;
import javax.swing.JCheckBox;
import javax.swing.JComponent;
import javax.swing.JSpinner;
import javax.swing.JTextField;
import javax.swing.LookAndFeel;
import javax.swing.UIManager;
import net.runelite.client.ui.ColorScheme;
import org.junit.After;
import org.junit.Before;
import org.junit.Test;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertNotNull;
import static org.junit.Assert.assertTrue;

/** The look's properties name ColorScheme's colours as @NAME, which no compiler checks: a colour gone leaves the settings pages blank. */
public class RuneLiteLAFTest
{
	private LookAndFeel before;

	@Before
	public void setUp()
	{
		before = UIManager.getLookAndFeel();
		assertTrue(RuneLiteLAF.setup());
	}

	@After
	public void tearDown() throws Exception
	{
		UIManager.setLookAndFeel(before);
	}

	@Test
	public void everyColourThePropertiesNameIsInColorScheme() throws Exception
	{
		Properties p = new Properties();
		try (InputStream is = RuneLiteLAF.class.getResourceAsStream("RuneLiteLAF.properties"))
		{
			p.load(new InputStreamReader(is, StandardCharsets.UTF_8));
		}
		Pattern name = Pattern.compile("@([A-Z][A-Z_]+)");
		int found = 0;
		for (Object value : p.values())
		{
			Matcher m = name.matcher((String) value);
			while (m.find())
			{
				found++;
				assertNotNull(m.group(), colour(m.group(1)));
			}
		}
		assertTrue(found > 0);
	}

	private static Object colour(String name) throws Exception
	{
		for (String field : new String[]{name + "_COLOR", name})
		{
			try
			{
				return ColorScheme.class.getField(field).get(null);
			}
			catch (NoSuchFieldException e)
			{
				// the other spelling, or none
			}
		}
		return null;
	}

	@Test
	public void theSettingsControlsPaint()
	{
		for (JComponent c : new JComponent[]{new JCheckBox(), new JButton("Reset"), new JSpinner(), new JTextField("1")})
		{
			c.setSize(60, 24);
			c.doLayout();
			BufferedImage image = new BufferedImage(60, 24, BufferedImage.TYPE_INT_ARGB);
			Graphics2D g = image.createGraphics();
			c.paint(g);
			g.dispose();
		}
		assertEquals(ColorScheme.CONTROL_COLOR.getRGB(), new Color(new JButton().getBackground().getRGB()).getRGB());
	}
}
