package net.runelite.client.plugins.camera;

import javax.inject.Inject;
import net.runelite.client.eventbus.Subscribe;
import net.runelite.client.events.ConfigChanged;
import net.runelite.client.plugins.Plugin;
import net.runelite.client.plugins.PluginDescriptor;
import rt4.AcademyCamera;

/**
 * academy: RuneLite's Camera plugin: zoom much further out and closer in, a wider camera angle, and the mouse,
 * camera speed, shake and Ctrl options. The work is the
 * client's own (rt4.AcademyCamera); this is its switch and options. Off, the camera is the game's own.
 */
@PluginDescriptor(
	name = "Camera",
	description = "Expands zoom limits, the camera's angle and draw distance when zoomed out, and adds mouse camera controls",
	tags = {"zoom", "limit", "vertical", "pitch", "camera", "click", "mouse", "invert", "shake", "speed"},
	enabledByDefault = false
)
public class CameraPlugin extends Plugin
{
	@Inject
	private CameraConfig config;

	@Override
	protected void startUp()
	{
		update(true);
	}

	@Override
	protected void shutDown()
	{
		update(false);
	}

	@Subscribe
	public void onConfigChanged(ConfigChanged e)
	{
		if (CameraConfig.GROUP.equals(e.getGroup()))
		{
			update(true);
		}
	}

	private void update(boolean on)
	{
		AcademyCamera.setControls(config.rightClickMovesCamera(), config.rightClickObjects(), config.rightClickExamine(), config.rightClickMenuBlocksCamera(),
			config.middleClickMenu(), config.invertYaw(), config.invertPitch(), config.cameraSpeed(), config.disableCameraShake(),
			ctrl(config.controlFunction()), config.ctrlZoomValue(), config.staysLow());
		AcademyCamera.set(on, config.innerLimit(), config.outerLimit(), config.zoomIncrement(), config.relaxCameraPitch(), config.farDraw());
	}

	private static int ctrl(CameraConfig.ControlFunction f)
	{
		switch (f)
		{
			case CONTROL_TO_ZOOM:
				return AcademyCamera.CTRL_HOLD;
			case CONTROL_TO_RESET:
				return AcademyCamera.CTRL_RESET;
			default:
				return AcademyCamera.CTRL_NONE;
		}
	}
}
