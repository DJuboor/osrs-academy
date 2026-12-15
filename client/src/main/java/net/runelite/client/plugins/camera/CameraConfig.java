package net.runelite.client.plugins.camera;

import net.runelite.client.config.Config;
import net.runelite.client.config.ConfigGroup;
import net.runelite.client.config.ConfigItem;
import net.runelite.client.config.ConfigSection;
import net.runelite.client.config.Range;

/**
 * academy: RuneLite's Camera options, under its own keys, in this client's units: the zoom is how far the camera
 * sits from you (the game's own 250 to 1200 without the plugin).
 */
@ConfigGroup(CameraConfig.GROUP)
public interface CameraConfig extends Config
{
	String GROUP = "zoom";

	@ConfigSection(name = "Mouse settings", description = "Moving the camera with the mouse.", position = 20)
	String mouseSettings = "mouseSettings";

	/** What Ctrl does (RuneLite's Control function). */
	enum ControlFunction
	{
		NONE("None"),
		CONTROL_TO_ZOOM("Hold to zoom"),
		CONTROL_TO_RESET("Reset zoom");

		private final String name;

		ControlFunction(String name)
		{
			this.name = name;
		}

		@Override
		public String toString()
		{
			return name;
		}
	}

	@ConfigItem(
		keyName = "inner",
		name = "Expand inner zoom limit",
		description = "Lets the camera come in much closer to you, to about two tiles.",
		position = 1
	)
	default boolean innerLimit()
	{
		return true;
	}

	@ConfigItem(
		keyName = "outerLimit",
		name = "Expand outer zoom limit",
		description = "How much further out the camera can go than the game's own limit (1200). 2400 is three times as far.",
		position = 2
	)
	@Range(min = 0, max = 2400)
	default int outerLimit()
	{
		return 1200;
	}

	@ConfigItem(
		keyName = "farDraw",
		name = "Draw far when zoomed out",
		description = "Zoomed far out, keeps drawing the world to your Draw distance setting (All Settings, Graphics) in front of you, trees, people and all, instead of the engine's shorter cutoff. Draws more, so it can be slower on a weak computer. A change shows fully after the next map load.",
		position = 3
	)
	default boolean farDraw()
	{
		return true;
	}

	@ConfigItem(
		keyName = "zoomIncrement",
		name = "Zoom speed",
		description = "How far one notch of the mouse wheel zooms (the game's own is 50).",
		position = 4
	)
	@Range(min = 5, max = 300)
	default int zoomIncrement()
	{
		return 50;
	}

	@ConfigItem(
		keyName = "relaxCameraPitch",
		name = "Expand pitch limit",
		description = "Lets the camera go lower, nearly level with the ground, and higher, to straight down from above.",
		position = 5
	)
	default boolean relaxCameraPitch()
	{
		return false;
	}

	@ConfigItem(
		keyName = "staysLow",
		name = "Camera stays low near buildings",
		description = "The game pushes the camera up near tall buildings and walls so they don't hide you. On, the camera stays where you put it.",
		position = 6
	)
	default boolean staysLow()
	{
		return false;
	}

	@ConfigItem(
		keyName = "controlFunction",
		name = "Control function",
		description = "What Ctrl does: Hold to zoom moves the camera to the reset zoom while Ctrl is held; Reset zoom moves it there when Ctrl is pressed.",
		position = 7
	)
	default ControlFunction controlFunction()
	{
		return ControlFunction.NONE;
	}

	@ConfigItem(
		keyName = "ctrlZoomValue",
		name = "Reset zoom position",
		description = "The zoom Ctrl moves the camera to (the game starts at 600).",
		position = 8
	)
	@Range(min = -150, max = 3600)
	default int ctrlZoomValue()
	{
		return 600;
	}

	@ConfigItem(
		keyName = "cameraSpeed",
		name = "Camera speed",
		description = "How fast the arrow keys and the mouse turn the camera, in per cent (100 is the game's own).",
		position = 9
	)
	@Range(min = 10, max = 500)
	default int cameraSpeed()
	{
		return 100;
	}

	@ConfigItem(
		keyName = "disableCameraShake",
		name = "Disable camera shake",
		description = "The camera no longer shakes (earthquakes, some special attacks and cutscenes).",
		position = 10
	)
	default boolean disableCameraShake()
	{
		return false;
	}

	@ConfigItem(
		keyName = "rightClickMovesCamera",
		name = "Right-click moves camera",
		description = "Dragging with the right button over the game turns the camera, as the middle button does.",
		position = 21,
		section = mouseSettings
	)
	default boolean rightClickMovesCamera()
	{
		return false;
	}

	@ConfigItem(
		keyName = "rightClickObjects",
		name = "Right-click objects",
		description = "Right-clicking something with options of its own (people, monsters, objects, items) opens the menu when 'Right-click moves camera' is on.",
		position = 22,
		section = mouseSettings
	)
	default boolean rightClickObjects()
	{
		return true;
	}

	@ConfigItem(
		keyName = "rightClickExamine",
		name = "Right-click examine",
		description = "Right-clicking something you can examine opens the menu when 'Right-click moves camera' is on.",
		position = 23,
		section = mouseSettings
	)
	default boolean rightClickExamine()
	{
		return false;
	}

	@ConfigItem(
		keyName = "rightClickMenuBlocksCamera",
		name = "Right-click menu blocks camera",
		description = "No camera turn when 'Right-click moves camera' is on and the right-click opened the menu.",
		position = 24,
		section = mouseSettings
	)
	default boolean rightClickMenuBlocksCamera()
	{
		return true;
	}

	@ConfigItem(
		keyName = "middleClickMenu",
		name = "Middle-button opens menu",
		description = "The middle button opens the menu, as a right-click does, instead of turning the camera.",
		position = 25,
		section = mouseSettings
	)
	default boolean middleClickMenu()
	{
		return false;
	}

	@ConfigItem(
		keyName = "invertYaw",
		name = "Invert yaw",
		description = "Makes moving the camera horizontally with the mouse backwards.",
		position = 26,
		section = mouseSettings
	)
	default boolean invertYaw()
	{
		return false;
	}

	@ConfigItem(
		keyName = "invertPitch",
		name = "Invert pitch",
		description = "Makes moving the camera vertically with the mouse backwards.",
		position = 27,
		section = mouseSettings
	)
	default boolean invertPitch()
	{
		return false;
	}
}
