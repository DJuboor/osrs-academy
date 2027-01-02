package rt4;

/**
 * academy: OSRS's All Settings: a window the size of the fixed game view, centred over the game, a
 * title bar with "Show more information" and the close button, categories down the left, a search line, and each
 * category's settings in one scrolling list under section headings, every row a checkbox, a slider or a dropdown, drawn
 * with OSRS's own sprites (sprites/osrs) and colours. It holds the academy's settings (academy-settings.json beside the jar),
 * 530's own (Preferences, applied as 530's Graphics and Audio Options scripts apply them) and the Options tab's toggles
 * (the world's varps, flipped with the tab's own buttons). The Options tab's "All Settings" button or /settings opens it;
 * Esc or the X closes it. While open it takes the keyboard (the search) and its area's clicks.
 */
public final class AcademySettings {
	static final int W = 512, H = 334, ROW = 26;
	// the category column, the search line and the list, in window coordinates
	static final int CAT_X = 10, CAT_W = 76, CAT_Y = 38, CAT_H = 24, CAT_STEP = 26;
	static final int CONTENT_X = 94, CONTENT_Y = 66, CONTENT_R = W - 6 - 16, CONTENT_B = H - 6;
	static final int ORANGE = 0xff981f, WHITE = 0xffffff, MUTED = 0x9f9f9f, YELLOW = 0xffff00;
	// OSRS's All Settings colours: title bar, column, list, alternate rows and the hovered one; buttons; fields
	static final int TITLE = 0x463d32, COLUMN = 0x494034, PANEL = 0x393228, ROW_A = 0x383127, ROW_B = 0x3c342a, ROW_OVER = 0x473e33;
	static final int BOX = 0x554c41, BOX_ON = 0x483e33, BOX_OVER = 0x625747, LIGHT = 0x726451, DARK = 0x2e2b23;
	static final int GROOVE = 0x464644, BLACK = 0x0d0d0b, FIELD = 0x463c31, FIELD_LIGHT = 0x454543, SEARCH = 0x372e22, SEARCH_LINE = 0x261d11;
	// OSRS sprites: the close button, the checkbox off and on, the slider's ends, middle and knob, the dropdown's arrow
	private static final int CLOSE = 535, CLOSE_OVER = 536, TICK_OFF = 2847, TICK_ON = 2848, SLIDER_L = 2852, SLIDER_M = 2855, SLIDER_R = 2857, KNOB = 2858, ARROW = 788;
	private static final int SLIDER_W = 150, CHOICE_W = 120, DROP_ROW = 18, DROP_ROWS = 8;
	private static final String[] CATEGORIES = {"Controls", "Display", "Audio", "Chat", "Interfaces", "World"};
	private static final int WORLD = 5; // drawn by AcademyWorld from the world's own table
	static final java.util.Set<String> worldsSetUp = new java.util.HashSet<>(); // orb URLs whose first-launch World panel has opened
	private static final int[] COLOURS = {0x00606a, 0x7f0000, 0x00007f, 0x006000, 0x6a006a, 0x804000, 0x000000};
	private static final String[] COLOUR_NAMES = {"Teal", "Red", "Blue", "Green", "Purple", "Brown", "Black"};

	public static boolean open;
	private static int category;
	private static final StringBuilder search = new StringBuilder();
	private static int x0 = -1, y0 = -1;
	private static long handledClick = -1;
	private static Setting dragging;
	private static boolean draggingScroll, moreInfo;
	private static float scrollPos; // drawn, eased toward scrollTarget
	private static int scrollTarget, contentHeight;
	private static Setting dropFor; // the open dropdown's setting
	private static Setting capturing; // the key row waiting for a key
	private static int dropX, dropY, dropScroll;
	private static final java.util.List<int[]> boxes = new java.util.ArrayList<>();
	private static final java.util.List<Runnable> acts = new java.util.ArrayList<>();
	// the phone: a finger on the list (AcademyPhone.Hold), and the clicks that follow a finger from its press (a slider's
	// knob, the scrollbar's thumb) rather than wait for it to let go
	private static final AcademyPhone.Hold hold = new AcademyPhone.Hold();
	private static final java.util.Set<Runnable> follows = new java.util.HashSet<>();

	/** A setting: its row's label, category and section, what it does, and how its value is read, changed and shown. */
	static final class Setting {
		final String name, category, kind; // kind: toggle, slider, choice, key
		final int min, max;
		final java.util.function.IntSupplier get;
		final java.util.function.IntConsumer set;
		final String[] choices;
		String section = "General", about = "";
		java.util.function.BooleanSupplier shown = () -> true;
		boolean world; // the world keeps it (a varp): not in AcademySync's copy

		Setting(String category, String name, String kind, int min, int max, String[] choices, java.util.function.IntSupplier get, java.util.function.IntConsumer set) {
			this.category = category;
			this.name = name;
			this.kind = kind;
			this.min = min;
			this.max = max;
			this.choices = choices;
			this.get = get;
			this.set = set;
		}

		Setting in(String section) {
			this.section = section;
			return this;
		}

		Setting about(String about) {
			this.about = about;
			return this;
		}

		/** Listed only while [shown] holds: a setting the world unlocks. */
		Setting when(java.util.function.BooleanSupplier shown) {
			this.shown = shown;
			return this;
		}
	}

	private static Setting toggle(String cat, String name, java.util.function.BooleanSupplier get, java.util.function.Consumer<Boolean> set) {
		return new Setting(cat, name, "toggle", 0, 1, null, () -> get.getAsBoolean() ? 1 : 0, v -> set.accept(v == 1));
	}

	private static Setting slider(String cat, String name, int min, int max, java.util.function.IntSupplier get, java.util.function.IntConsumer set) {
		return new Setting(cat, name, "slider", min, max, null, get, set);
	}

	private static Setting hotkey(int tab) {
		return new Setting("Controls", AcademyAiPlay.tabKey(AcademyHotkeys.TABS[tab]), "key", 0, 0, null, () -> AcademyHotkeys.keys[tab], v -> AcademyHotkeys.set(tab, v)).in("Tab keys");
	}

	/** One of the Options tab's toggles: the world keeps it in a varp (on when the varp is onValue) and flips it on the tab's button. */
	private static Setting server(String cat, String name, int varp, int onValue, int button) {
		Setting s = toggle(cat, name, () -> VarpDomain.varp[varp] == onValue, v -> press(button));
		s.world = true;
		return s;
	}

	/** The world's own Options tab buttons, from here up: no component of the cache's tab (Random events 100, Vial smashing 101). */
	private static final int WORLD_BUTTONS = 100;

	/**
	 * The Options tab's button as its first op. ClientProt sends nothing for a button the tab has no component for, so
	 * the world's own go as the packet IF_ACTION_1 itself (the Random events row had never reached the world).
	 */
	private static void press(int button) {
		int id = AcademyOptionsTab.OPTIONS << 16 | button;
		if (button < WORLD_BUTTONS) {
			ClientProt.sendButtonClick(JagString.EMPTY, -1, 1, id);
		} else {
			Protocol.outboundBuffer.p1isaac(155);
			Protocol.outboundBuffer.p4(id);
			Protocol.outboundBuffer.p2(-1);
		}
	}

	/** One of 530's graphics toggles: set, written, then the scene told as its Graphics Options script tells it. */
	private static Setting graphics(String name, java.util.function.BooleanSupplier get, java.util.function.Consumer<Boolean> set, boolean rebuild) {
		return toggle("Display", name, get, v -> {
			set.accept(v);
			if (rebuild) {
				ScriptRunner.refreshGameStateAfterSettingsChange();
			}
			Preferences.write(GameShell.signLink);
			Preferences.sentToServer = false;
		}).in("Graphics");
	}

	/** The world's vial smashing (content.item.VialSmash): 0 not learnt, 1 learnt and off, 2 on. */
	static final int VARP_VIAL_SMASH = 3994;

	static final Setting[] SETTINGS = {
		toggle("Controls", "Zoom with the mouse wheel", () -> AcademyZoom.enabled, v -> AcademyZoom.enabled = v).about("Scrolling the mouse wheel over the game zooms the camera in and out."),
		toggle("Controls", "Shift-click in the bank: one, or eat and wear", () -> AcademyBank.shiftOne, v -> AcademyBank.shiftOne = v).about("With Shift held, a click in the bank takes one, and a click in the bank's inventory eats or wears."),
		toggle("Controls", "Left-click Trade on shopkeepers", () -> AcademyMenu.tradeFirst, v -> AcademyMenu.tradeFirst = v).about("Trade, not Talk-to, is the left click on anyone who keeps a shop."),
		toggle("Controls", "Shift + right-click to swap left clicks", () -> AcademyMenu.shiftSwaps, v -> AcademyMenu.shiftSwaps = v).about("Hold Shift and right-click anything to choose which of its options is the left click."),
		server("Controls", "One mouse button", 170, 1, 6).about("Left-click opens the menu wherever there is more than one option, as on a one-button mouse."),
		server("Controls", "Accept aid", 427, 1, 7).about("Other players may cast spells such as Cure Me and Vengeance Other on you."),
		server("Controls", "Random events", 3995, 1, 100).about("Random events come for you on a world that leaves them off (the world says so if they are on for everyone)."),
		server("Controls", "Vial smashing", VARP_VIAL_SMASH, 2, 101).when(() -> VarpDomain.varp[VARP_VIAL_SMASH] > 0).about("A potion's empty vial is smashed as you finish it. Learnt by finishing Alfred Grimhand's Barcrawl."),
		toggle("Controls", "Hide followers on monsters", () -> ScriptRunner.hideFollowersUnderMonsters, v -> ScriptRunner.hideFollowersUnderMonsters = v).about("A pet or familiar standing on or over a monster is not drawn, so clicks go to the monster."),
		hotkey(0).about("Click, then press the key that opens this tab: any key. Backspace clears it, Esc keeps it. Keys other than F1-F12 work while you are not typing."),
		hotkey(1),
		hotkey(2),
		hotkey(3),
		hotkey(4),
		hotkey(5),
		hotkey(6),
		hotkey(7),
		hotkey(8),
		hotkey(9),
		hotkey(10),
		hotkey(11),
		hotkey(12),
		hotkey(13),
		hotkey(14).about("Opens a line to say what went wrong; Enter sends it with a picture of your screen and your game's state to the world's owner."),
		slider("Display", "Brightness", 1, 4, () -> Preferences.brightness, AcademySettings::setBrightness).in("Graphics").about("How bright the game is drawn."),
		slider("Display", "Draw distance", 25, 50, GlobalJsonConfig::drawDistance, v -> GlobalJsonConfig.drawDistanceOverride = v).in("Graphics").about("How many tiles away the scene is drawn. Takes effect at the next map load."),
		// OSRS's Hide roofs: on, every roof is hidden (530's roof mode 1); off, the roof over where you stand (mode 2)
		toggle("Display", "Hide roofs", AcademySettings::hideRoofs, AcademySettings::hideRoofs).in("Graphics").about("Every roof is hidden, so you can see into every building. Off, only the roof over where you stand is."),
		graphics("Ground decorations", () -> Preferences.showGroundDecorations, v -> Preferences.showGroundDecorations = v, true).about("Grass, flowers and other small things on the ground."),
		graphics("Ground textures", () -> Preferences.manyGroundTextures, v -> Preferences.manyGroundTextures = v, false).about("Textures on the ground, rather than flat colour."),
		graphics("Idle animations", () -> Preferences.manyIdleAnimations, v -> Preferences.manyIdleAnimations = v, false).about("Scenery and creatures move while nothing is happening to them."),
		toggle("Display", "Smooth animations", () -> SeqType.applyTweening, v -> SeqType.applyTweening = v).in("Graphics").about("Players, creatures and scenery move smoothly from one animation frame to the next. Off, most of them step from frame to frame, as in 2009."),
		graphics("Flickering effects", () -> Preferences.flickeringEffectsOn, v -> Preferences.flickeringEffectsOn = v, false).about("Fires and other lights flicker."),
		graphics("Character shadows", () -> Preferences.characterShadowsOn, v -> Preferences.characterShadowsOn = v, false).about("Players and creatures cast a shadow on the ground."),
		slider("Display", "Camera zoom", 0, AcademyCamera.SLIDER, () -> AcademyCamera.toSlider(Camera.ZOOM), v -> Camera.ZOOM = AcademyCamera.fromSlider(v)) /* academy: over the Camera plugin's limits of the moment */.in("Camera").about("How far the camera sits from you."),
		slider("Display", "Minimap zoom", -128, 256, () -> -AcademyZoom.minimap, v -> AcademyZoom.minimap = -v).in("Camera").about("How much of the map the minimap shows."),
		toggle("Display", "Solid chat box and side panel (resizable)", () -> AcademyUi.opaque, v -> AcademyUi.opaque = v).in("Resizable").about("In resizable mode the chat box and side panel have a solid background, not see-through."),
		slider("Audio", "Music volume", 0, 255, () -> Preferences.musicVolume, AcademySettings::setMusic).in("Volume"),
		slider("Audio", "Sound effects volume", 0, 127, () -> Preferences.soundEffectVolume, v -> {
			Preferences.soundEffectVolume = v;
			AcademyJingle.soundEffectVolumeSet(v);
			Preferences.write(GameShell.signLink);
		}).in("Volume"),
		slider("Audio", "Area sounds volume", 0, 127, () -> Preferences.ambientSoundsVolume, v -> {
			Preferences.ambientSoundsVolume = v;
			Preferences.write(GameShell.signLink);
		}).in("Volume").about("Sounds of the place around you, such as the sea and birds."),
		toggle("Audio", "Stereo sound", () -> Preferences.stereo, v -> {
			Preferences.stereo = v;
			client.reinitAudio();
			Preferences.write(GameShell.signLink);
			Preferences.sentToServer = false;
		}).in("Sound").about("Sounds come from the side they happen on."),
		toggle("Chat", "Press Enter to Chat", () -> AcademyChat.enterChat, v -> AcademyChat.enterChat = v).about("Typing does nothing until Enter opens the chat line, so keys can be hotkeys."),
		toggle("Chat", "Collection log - New addition notification", () -> AcademyCollectionLog.notify, v -> AcademyCollectionLog.notify = v).about("A chat message when an item is added to your collection log for the first time."),
		server("Chat", "Chat effects", 171, 0, 4).about("Messages can be coloured and animated (red:, wave:, and the like)."),
		server("Chat", "Split private chat", 287, 1, 5).about("Private messages show above the chat box, apart from public chat."),
		new Setting("Chat", "Co-pilot's chat colour", "choice", 0, COLOURS.length - 1, COLOUR_NAMES, () -> colourIndex(AcademyChat.copilotColour), v -> AcademyChat.copilotColour = COLOURS[v]).about("The colour of the co-pilot's lines in the chat box.").when(AcademyAiPlay::on),
		toggle("Interfaces", "Co-pilot tab", () -> AcademyCopilot.shown, v -> AcademyCopilot.shown = v).about("The co-pilot's tab in the side panel.").when(AcademyAiPlay::on),
		toggle("Interfaces", "Wiki banner under the world map", () -> AcademyWiki.shown, v -> AcademyWiki.shown = v).about("Lookup opens the wiki page of anything you click next."),
		toggle("Interfaces", "OSRS bank buttons (where the world has them)", () -> AcademyBank.barEnabled, v -> AcademyBank.barEnabled = v).about("The bank's quantity, placeholder and note buttons along its bottom."),
	};

	/** A row the phone and the desktop each keep their own of: the camera's zoom, which a pinch or the wheel moves. */
	private static final String CAMERA_ZOOM = "Camera zoom";

	/** The rows AcademySync keeps on the world, by name: every row but the world's own and the camera's zoom. */
	static java.util.Map<String, Integer> shared() {
		java.util.Map<String, Integer> m = new java.util.LinkedHashMap<>();
		for (Setting s : SETTINGS) {
			if (!s.world && !s.name.equals(CAMERA_ZOOM)) {
				m.put(s.name, s.get.getAsInt());
			}
		}
		return m;
	}

	/** AcademySync's rows, each set through its own row's setter where it differs (a slider or a choice kept in its range). */
	static void take(java.util.Map<?, ?> rows) {
		for (Setting s : SETTINGS) {
			Object v = rows.get(s.name);
			if (s.world || s.name.equals(CAMERA_ZOOM) || !(v instanceof Number)) {
				continue;
			}
			int n = ((Number) v).intValue();
			if (!s.kind.equals("key")) {
				n = Math.max(s.min, Math.min(s.max, n));
			}
			if (n != s.get.getAsInt()) {
				s.set.accept(n);
			}
		}
	}

	private static int colourIndex(int colour) {
		for (int i = 0; i < COLOURS.length; i++) {
			if (COLOURS[i] == colour) {
				return i;
			}
		}
		return 0;
	}

	static boolean hideRoofs() {
		return !Preferences.removeRoofsSelectively;
	}

	static void hideRoofs(boolean hide) {
		Preferences.removeRoofsSelectively = !hide;
		ScriptRunner.updateRoofRemovalMode();
		Preferences.write(GameShell.signLink);
	}

	private static void setBrightness(int v) {
		Preferences.brightness = v;
		Rasteriser.setBrightness(v == 1 ? 0.9F : v == 2 ? 0.8F : v == 3 ? 0.7F : 0.6F);
		ObjTypeList.clearSprites();
		Preferences.write(GameShell.signLink);
	}

	private static void setMusic(int v) {
		if (v == Preferences.musicVolume) {
			return;
		}
		if (AcademyJingle.isEffect()) {
			// the music follows once the level up's jingle is over (AcademyJingle.resume)
		} else if (Preferences.musicVolume == 0 && MusicPlayer.groupId != -1) {
			AcademyJingle.stop();
			MidiPlayer.playImmediate(client.js5Archive6, MusicPlayer.groupId, v);
			MidiPlayer.jingle = false;
		} else if (v == 0) {
			AcademyJingle.stop();
			MidiPlayer.stop();
			MidiPlayer.jingle = false;
		} else {
			MidiPlayer.setVolume(v);
		}
		Preferences.musicVolume = v;
		Preferences.write(GameShell.signLink);
	}

	// ---- the academy's settings on disk ----

	/** Reads academy-settings.json once, at start. */
	public static void load() {
		renamed(new java.io.File("lab-settings.json"), new java.io.File("academy-settings.json"));
		load(file());
	}

	/** [now], from [old] where only that is there: the file's old name, in an install that kept it. */
	static void renamed(java.io.File old, java.io.File now) {
		if (!now.exists() && old.isFile() && !old.renameTo(now)) {
			System.err.println(old + " not renamed to " + now);
		}
	}

	private static java.io.File file() {
		return net.runelite.client.config.SettingsFile.small("academy-settings.json");
	}

	static void load(java.io.File file) {
		if (!file.isFile()) {
			return;
		}
		try {
			java.util.Map<?, ?> m = new com.google.gson.Gson().fromJson(new String(java.nio.file.Files.readAllBytes(file.toPath()), "UTF-8"), java.util.Map.class);
			AcademyZoom.enabled = bool(m, "wheelZoom", AcademyZoom.enabled);
			AcademyBank.shiftOne = bool(m, "shiftOne", AcademyBank.shiftOne);
			AcademyMenu.tradeFirst = bool(m, "tradeFirst", AcademyMenu.tradeFirst);
			AcademyMenu.shiftSwaps = bool(m, "shiftSwaps", AcademyMenu.shiftSwaps);
			SeqType.applyTweening = bool(m, "smoothAnimations", SeqType.applyTweening);
			AcademyUi.opaque = bool(m, "opaque", AcademyUi.opaque);
			AcademyChat.enterChat = bool(m, "enterChat", AcademyChat.enterChat);
			AcademyCopilot.shown = bool(m, "copilotTab", AcademyCopilot.shown);
			AcademyWiki.shown = bool(m, "wikiBanner", AcademyWiki.shown);
			AcademyBank.barEnabled = bool(m, "bankBar", AcademyBank.barEnabled);
			AcademyCollectionLog.notify = bool(m, "collectionLogNotify", AcademyCollectionLog.notify);
			ScriptRunner.hideFollowersUnderMonsters = bool(m, "hideFollowers", ScriptRunner.hideFollowersUnderMonsters);
			moreInfo = bool(m, "moreInfo", moreInfo);
			AcademyChatFilter.load(bool(m, "gameFilter", AcademyChatFilter.on));
			AcademySpellFilter.load(m.get("spellFilters"));
			AcademyWorldMap.load(m.get("worldMap"));
			if (m.get("tabHotkeys") instanceof java.util.List) {
				java.util.List<?> saved = (java.util.List<?>) m.get("tabHotkeys");
				for (int i = 0; i < Math.min(saved.size(), AcademyHotkeys.keys.length); i++) {
					AcademyHotkeys.keys[i] = ((Number) saved.get(i)).intValue();
				}
			}
			if (m.get("worldsSetUp") instanceof java.util.List) {
				for (Object w : (java.util.List<?>) m.get("worldsSetUp")) {
					worldsSetUp.add(String.valueOf(w));
				}
			}
			if (m.get("copilotColour") instanceof Number) {
				AcademyChat.copilotColour = ((Number) m.get("copilotColour")).intValue();
			}
			if (m.get("drawDistance") instanceof Number) {
				GlobalJsonConfig.drawDistanceOverride = ((Number) m.get("drawDistance")).intValue();
			}
			if (m.get("minimapZoom") instanceof Number) {
				AcademyZoom.minimap = ((Number) m.get("minimapZoom")).intValue();
			}
			if (m.get("cameraZoom") instanceof Number) {
				Camera.ZOOM = AcademyCamera.clampSaved(((Number) m.get("cameraZoom")).intValue()); // academy: within the Camera plugin's widest limits
			}
			if (m.get("bankExpanded") instanceof Number) {
				AcademyBank.expanded = ((Number) m.get("bankExpanded")).intValue();
			}
		} catch (Exception e) {
			System.err.println("academy-settings.json not read: " + e);
		}
	}

	private static boolean bool(java.util.Map<?, ?> m, String key, boolean fallback) {
		Object v = m.get(key);
		return v instanceof Boolean ? (Boolean) v : fallback;
	}

	static void save() {
		save(file());
		AcademySync.changed();
	}

	static void save(java.io.File file) {
		java.util.Map<String, Object> m = new java.util.LinkedHashMap<>();
		m.put("wheelZoom", AcademyZoom.enabled);
		m.put("shiftOne", AcademyBank.shiftOne);
		m.put("tradeFirst", AcademyMenu.tradeFirst);
		m.put("shiftSwaps", AcademyMenu.shiftSwaps);
		m.put("smoothAnimations", SeqType.applyTweening);
		m.put("opaque", AcademyUi.opaque);
		m.put("enterChat", AcademyChat.enterChat);
		m.put("copilotColour", AcademyChat.copilotColour);
		m.put("copilotTab", AcademyCopilot.shown);
		m.put("wikiBanner", AcademyWiki.shown);
		m.put("bankBar", AcademyBank.barEnabled);
		m.put("collectionLogNotify", AcademyCollectionLog.notify);
		m.put("hideFollowers", ScriptRunner.hideFollowersUnderMonsters);
		m.put("gameFilter", AcademyChatFilter.on);
		m.put("spellFilters", AcademySpellFilter.saved());
		m.put("worldMap", AcademyWorldMap.saved());
		m.put("moreInfo", moreInfo);
		m.put("tabHotkeys", AcademyHotkeys.keys);
		if (GlobalJsonConfig.drawDistanceOverride > 0) {
			m.put("drawDistance", GlobalJsonConfig.drawDistanceOverride);
		}
		m.put("minimapZoom", AcademyZoom.minimap);
		m.put("cameraZoom", Camera.ZOOM);
		m.put("bankExpanded", AcademyBank.expanded);
		m.put("worldsSetUp", worldsSetUp);
		try {
			net.runelite.client.config.SettingsFile.write(file, new com.google.gson.GsonBuilder().setPrettyPrinting().create().toJson(m).getBytes("UTF-8"));
		} catch (Exception e) {
			System.err.println("academy-settings.json not written: " + e);
		}
	}

	// ---- opening ----

	public static void show() {
		open = true;
		search.setLength(0);
		scrollTo(0);
		dropFor = null;
		if (category == WORLD) {
			AcademyWorld.fetch();
		}
	}

	/** Open on the World category (an administrator's first login to a world). */
	static void showWorld() {
		show();
		category = WORLD;
		AcademyWorld.scroll = 0;
		AcademyWorld.fetch();
	}

	static int x0() {
		return x0;
	}

	static int y0() {
		return y0;
	}

	private static void hide() {
		open = false;
		capturing = null;
		dragging = null;
		draggingScroll = false;
		dropFor = null;
		hold.release();
		save();
	}

	private static void scrollTo(int y) {
		scrollTarget = y;
		scrollPos = y;
	}

	private static void choose(int c) {
		category = c;
		capturing = null;
		search.setLength(0);
		scrollTo(0);
		dropFor = null;
		if (c == WORLD) {
			AcademyWorld.scroll = 0;
			AcademyWorld.fetch();
		}
	}

	/** The list: section headings (Strings) and settings. A search lists its matches under their categories. */
	static java.util.List<Object> lines() {
		java.util.List<Object> out = new java.util.ArrayList<>();
		String q = search.toString().trim().toLowerCase();
		String heading = null;
		for (Setting s : SETTINGS) {
			if (!s.shown.getAsBoolean()) {
				continue;
			}
			boolean match = q.isEmpty() ? s.category.equals(CATEGORIES[category]) : (s.name + " " + s.section + " " + s.category + " " + s.about).toLowerCase().contains(q);
			if (!match) {
				continue;
			}
			String h = q.isEmpty() ? s.section : s.category;
			if (!h.equals(heading)) {
				out.add(h);
				heading = h;
			}
			out.add(s);
		}
		return out;
	}

	// ---- input ----

	/** The frame's key queue while open: typing goes to the search; Esc closes a dropdown, else the window. Empties the queue. */
	public static void keys() {
		boolean bound = false;
		for (int i = 0; i < InterfaceList.keyQueueSize; i++) {
			int code = InterfaceList.keyCodes[i], c = InterfaceList.keyChars[i];
			if (bound) {
				break; // the bound key's own typed character, and anything after it this frame
			}
			if (capturing != null) { // a key row takes the next key
				if (code == Keyboard.KEY_BACK_SPACE) {
					capturing.set.accept(0);
				} else if (AcademyHotkeys.bindable(code)) {
					capturing.set.accept(code);
				} else if (code != 13) {
					continue; // Enter or a modifier: still waiting
				}
				capturing = null;
				save();
				bound = true;
				continue;
			}
			if (code == 13) {
				if (dropFor != null) {
					dropFor = null;
				} else {
					hide();
				}
			} else if (code == Keyboard.KEY_BACK_SPACE) {
				if (search.length() > 0) {
					search.setLength(search.length() - 1);
				}
				scrollTo(0);
				dropFor = null;
			} else if (c >= 32 && c < 127 && search.length() < 30) {
				search.append((char) c);
				scrollTo(0);
				dropFor = null;
			}
		}
		InterfaceList.keyQueueSize = 0;
	}

	/** Over the window: nothing beneath it gets the menu or the wheel. */
	public static boolean over() {
		return at(Mouse.lastMouseX, Mouse.lastMouseY);
	}

	/** Whether x, y is on the window. */
	static boolean at(int x, int y) {
		return open && x0 >= 0 && x >= x0 && x < x0 + W && y >= y0 && y < y0 + H;
	}

	public static void menu() {
		if (!over() || Cs1ScriptRunner.isMenuOpen) {
			return;
		}
		while (MiniMenu.size > 1) {
			AcademyMenu.remove(MiniMenu.size - 1);
		}
	}

	/** In the game loop: clicks (and a slider's or the scrollbar's drag) inside the window; the wheel scrolls its list or an open dropdown. */
	public static void click() {
		if (!open) {
			return;
		}
		if (over() && MouseWheel.wheelRotation != 0) {
			if (dropFor != null) {
				dropScroll = Math.max(0, Math.min(dropFor.choices.length - DROP_ROWS, dropScroll + MouseWheel.wheelRotation));
			} else if (worldShown()) {
				AcademyWorld.scroll = Math.max(0, AcademyWorld.scroll + MouseWheel.wheelRotation);
			} else {
				scrollTarget = clampScroll(scrollTarget + MouseWheel.wheelRotation * ROW);
			}
			AcademyZoom.consumed = true;
		}
		if (dragging != null || draggingScroll) {
			if (Mouse.pressedButton == 0) {
				if (dragging != null) {
					save();
				}
				dragging = null;
				draggingScroll = false;
			} else if (dragging != null) {
				slide(dragging, Mouse.lastMouseX);
			} else {
				scrollToMouse(Mouse.lastMouseY);
			}
		}
		if (hold.held()) { // the phone's finger on the list: it scrolls it, or is the click where it landed when let go
			if (Mouse.pressedButton != 0) {
				int dy = hold.dragged();
				if (dy != 0) {
					dragList(hold.from(), dy);
				}
				return;
			}
			int[] at = hold.release();
			if (at != null) {
				act(at[0] - x0, at[1] - y0);
			}
			return;
		}
		// where the click landed, not where the pointer is now: a phone's quick tap has let go, and the pointer left the
		// screen with it, before the loop reads the click (a setting took a double tap)
		if (Mouse.clickButton != 1 || Mouse.clickTime == handledClick || !at(Mouse.clickX, Mouse.clickY)) {
			return;
		}
		handledClick = Mouse.clickTime;
		int x = Mouse.clickX - x0, y = Mouse.clickY - y0;
		Runnable a = actAt(x, y);
		boolean list = dropFor != null || in(x, y, CONTENT_X, CONTENT_Y, CONTENT_R + 16 - CONTENT_X, CONTENT_B - CONTENT_Y);
		if (list && !follows.contains(a) && hold.press(dropFor != null ? dropScroll : worldShown() ? AcademyWorld.scroll : scrollTarget)) {
			return;
		}
		if (a != null) {
			a.run();
		}
	}

	/** The click at x, y in the window: the topmost box's. */
	private static void act(int x, int y) {
		Runnable a = actAt(x, y);
		if (a != null) {
			a.run();
		}
	}

	private static Runnable actAt(int x, int y) {
		for (int i = boxes.size() - 1; i >= 0; i--) {
			int[] b = boxes.get(i);
			if (x >= b[0] && y >= b[1] && x < b[0] + b[2] && y < b[1] + b[3]) {
				return acts.get(i);
			}
		}
		return null;
	}

	/** A finger has dragged the list dy pixels down from where it landed (the open dropdown's, the World's, else the settings'). */
	private static void dragList(int from, int dy) {
		if (dropFor != null) {
			dropScroll = Math.max(0, Math.min(dropFor.choices.length - DROP_ROWS, from - dy / DROP_ROW));
		} else if (worldShown()) {
			AcademyWorld.scroll = Math.max(0, from - dy / ROW);
		} else {
			scrollTo(clampScroll(from - dy));
		}
	}

	private static int clampScroll(int y) {
		return Math.max(0, Math.min(y, contentHeight - (CONTENT_B - CONTENT_Y)));
	}

	/** The scrollbar's thumb follows the mouse. */
	private static void scrollToMouse(int mouseY) {
		int track = CONTENT_B - CONTENT_Y - 32;
		float at = (mouseY - y0 - CONTENT_Y - 16) / (float) Math.max(1, track);
		scrollTo(clampScroll(Math.round(at * (contentHeight - (CONTENT_B - CONTENT_Y)))));
	}

	private static int sliderX() {
		return CONTENT_R - 10 - SLIDER_W;
	}

	private static void slide(Setting s, int mouseX) {
		int x = mouseX - x0 - sliderX() - 8;
		int v = s.min + Math.round((s.max - s.min) * Math.max(0, Math.min(SLIDER_W - 16, x)) / (float) (SLIDER_W - 16));
		if (v != s.get.getAsInt()) {
			s.set.accept(v);
		}
	}

	// ---- drawing ----

	private static boolean worldShown() {
		return search.length() == 0 && category == WORLD;
	}

	public static void draw() {
		AcademyWorld.firstLaunch();
		AcademyUpdate.frame(); // academy: a staged update's chat line, What's new after one moved in
		if (!open || Fonts.p11Full == null || Fonts.p12Full == null || Fonts.b12Full == null) {
			return;
		}
		x0 = Math.max(0, (GameShell.canvasWidth - W) / 2);
		y0 = Math.max(0, (GameShell.canvasHeight - H) / 2 - 40);
		boxes.clear();
		acts.clear();
		follows.clear();
		int[] clip = new int[4];
		AcademyDraw.saveClip(clip);
		AcademyDraw.setClip(x0, y0, x0 + W, y0 + H);
		frame();
		// the title bar
		int mx = Mouse.lastMouseX - x0, my = Mouse.lastMouseY - y0;
		Fonts.b12Full.renderCenter(JagString.of("Settings"), x0 + W / 2, y0 + 22, ORANGE, 0);
		boolean overClose = in(mx, my, W - 32, 5, 26, 23);
		sprite(overClose ? CLOSE_OVER : CLOSE, W - 32, 5);
		hit(W - 32, 5, 26, 23, AcademySettings::hide);
		int infoW = 150;
		bevel(8, 7, infoW, 20, in(mx, my, 8, 7, infoW, 20) ? BOX_OVER : BOX);
		String word = moreInfo ? "less" : "more";
		int tw = Fonts.p12Full.getStringWidth(JagString.of("Show " + word + " information"));
		int tx = x0 + 8 + (infoW - tw) / 2;
		Fonts.p12Full.renderLeft(JagString.of("Show "), tx, y0 + 22, ORANGE, 0);
		tx += Fonts.p12Full.getStringWidth(JagString.of("Show "));
		Fonts.p12Full.renderLeft(JagString.of(word), tx, y0 + 22, WHITE, 0);
		tx += Fonts.p12Full.getStringWidth(JagString.of(word + " "));
		Fonts.p12Full.renderLeft(JagString.of("information"), tx, y0 + 22, ORANGE, 0);
		hit(8, 7, infoW, 20, () -> {
			moreInfo = !moreInfo;
			save();
		});
		// the categories
		for (int i = 0; i < CATEGORIES.length; i++) {
			int n = i, y = CAT_Y + i * CAT_STEP;
			boolean on = search.length() == 0 && category == i, hover = in(mx, my, CAT_X, y, CAT_W, CAT_H);
			bevel(CAT_X, y, CAT_W, CAT_H, on ? BOX_ON : hover ? BOX_OVER : BOX);
			Fonts.p12Full.renderCenter(JagString.of(CATEGORIES[i]), x0 + CAT_X + CAT_W / 2, y0 + y + 17, hover && !on ? WHITE : ORANGE, 0);
			hit(CAT_X, y, CAT_W, CAT_H, () -> choose(n));
		}
		// the search line
		Fonts.p12Full.renderLeft(JagString.of("Search:"), x0 + CONTENT_X + 6, y0 + 54, ORANGE, 0);
		searchField(CONTENT_X + 56, 39, W - 10 - CONTENT_X - 56, 22);
		String q = search.toString();
		boolean blink = System.currentTimeMillis() / 500 % 2 == 0;
		Fonts.p12Full.renderLeft(JagString.of(clean(q) + (blink ? "*" : "")), x0 + CONTENT_X + 64, y0 + 55, q.isEmpty() ? ORANGE : WHITE, 0);
		// the list
		AcademyDraw.setClip(x0 + CONTENT_X, y0 + CONTENT_Y, x0 + CONTENT_R + 16, y0 + CONTENT_B);
		AcademyDraw.fillRect(x0 + CONTENT_X, y0 + CONTENT_Y, CONTENT_R + 16 - CONTENT_X, CONTENT_B - CONTENT_Y, PANEL);
		if (worldShown()) {
			AcademyWorld.draw();
		} else {
			list(mx, my);
		}
		AcademyDraw.setClip(x0, y0, x0 + W, y0 + H);
		if (dropFor != null) {
			dropdown(mx, my);
		}
		AcademyDraw.restoreClip(clip);
	}

	/** OSRS's window: a dark steel edge, the title bar over a groove, and the category column's groove. */
	private static void frame() {
		int[] edge = {BLACK, 0x252522, 0x121210, 0x252522, 0x36332c, 0x555551};
		for (int i = 0; i < edge.length; i++) {
			AcademyDraw.drawRect(x0 + i, y0 + i, W - 2 * i, H - 2 * i, edge[i]);
		}
		AcademyDraw.fillRect(x0 + 6, y0 + 6, W - 12, H - 12, COLUMN);
		AcademyDraw.fillRect(x0 + 6, y0 + 6, W - 12, 22, TITLE);
		int[] groove = {GROOVE, 0x0f0f0d, 0x141412, 0x474845};
		for (int i = 0; i < groove.length; i++) {
			AcademyDraw.drawHorizontalLine(x0 + 6, y0 + 28 + i, W - 12, groove[i]);
		}
		AcademyDraw.drawVerticalLine(x0 + CONTENT_X - 6, y0 + 32, H - 38, GROOVE);
		AcademyDraw.drawVerticalLine(x0 + CONTENT_X - 5, y0 + 32, H - 38, BLACK);
		AcademyDraw.drawVerticalLine(x0 + CONTENT_X - 4, y0 + 32, H - 38, GROOVE);
	}

	private static void list(int mx, int my) {
		java.util.List<Object> lines = lines();
		int labelX = CONTENT_X + 8, aboutW = CONTENT_R - CONTENT_X - 24;
		int total = 0;
		for (Object o : lines) {
			total += height(o, aboutW);
		}
		contentHeight = total;
		scrollTarget = clampScroll(scrollTarget);
		scrollPos += (scrollTarget - scrollPos) * 0.35F;
		if (Math.abs(scrollTarget - scrollPos) < 0.5F) {
			scrollPos = scrollTarget;
		}
		if (lines.isEmpty()) {
			Fonts.p12Full.renderCenter(JagString.of("No settings match your search."), x0 + (CONTENT_X + CONTENT_R) / 2, y0 + CONTENT_Y + 30, ORANGE, 0);
		}
		int y = CONTENT_Y - Math.round(scrollPos), stripe = 0;
		boolean pointer = dropFor == null && dragging == null && !draggingScroll;
		for (Object o : lines) {
			int h = height(o, aboutW);
			if (y + h > CONTENT_Y && y < CONTENT_B) {
				if (o instanceof String) {
					Fonts.b12Full.renderCenter(JagString.of((String) o), x0 + (CONTENT_X + CONTENT_R) / 2, y0 + y + 18, WHITE, 0);
				} else {
					Setting s = (Setting) o;
					boolean hover = pointer && in(mx, my, CONTENT_X, Math.max(y, CONTENT_Y), CONTENT_R - CONTENT_X, Math.min(y + h, CONTENT_B) - Math.max(y, CONTENT_Y));
					AcademyDraw.fillRect(x0 + CONTENT_X, y0 + y, CONTENT_R - CONTENT_X, h, hover ? ROW_OVER : stripe % 2 == 0 ? ROW_A : ROW_B);
					row(s, y, h, labelX, aboutW);
				}
			}
			if (o instanceof Setting) {
				stripe++;
			}
			y += h;
		}
		int view = CONTENT_B - CONTENT_Y;
		if (contentHeight > view && AcademyScrollbar.render(Math.round(scrollPos), contentHeight, x0 + CONTENT_R, y0 + CONTENT_Y, view)) {
			hit(CONTENT_R, CONTENT_Y, 16, 16, () -> scrollTarget = clampScroll(scrollTarget - ROW));
			hit(CONTENT_R, CONTENT_B - 16, 16, 16, () -> scrollTarget = clampScroll(scrollTarget + ROW));
			hit(CONTENT_R, CONTENT_Y + 16, 16, view - 32, () -> {
				draggingScroll = true;
				scrollToMouse(Mouse.clickY);
			});
			follows.add(acts.get(acts.size() - 1));
		}
	}

	private static int height(Object o, int aboutW) {
		if (o instanceof String || !moreInfo || ((Setting) o).about.isEmpty()) {
			return ROW;
		}
		return ROW + 13 * wrap(((Setting) o).about, aboutW).size() + 2;
	}

	private static void row(Setting s, int y, int h, int labelX, int aboutW) {
		text(Fonts.p12Full, s.name, labelX, y + 18, ORANGE);
		if (moreInfo && !s.about.isEmpty()) {
			java.util.List<String> lines = wrap(s.about, aboutW);
			for (int i = 0; i < lines.size(); i++) {
				text(Fonts.p11Full, lines.get(i), labelX, y + ROW + 9 + 13 * i, MUTED);
			}
		}
		int v = s.get.getAsInt();
		int top = Math.max(y, CONTENT_Y), bottom = Math.min(y + h, CONTENT_B); // the row's clickable part, inside the list
		if (bottom <= top) {
			return;
		}
		if (s.kind.equals("toggle")) {
			sprite(v == 1 ? TICK_ON : TICK_OFF, CONTENT_R - 28, y + 4);
			hit(CONTENT_X, top, CONTENT_R - CONTENT_X, bottom - top, () -> {
				s.set.accept(1 - s.get.getAsInt());
				save();
			});
		} else if (s.kind.equals("slider")) {
			int sx = sliderX();
			sprite(SLIDER_L, sx, y + 5);
			for (int x = sx + 16; x < sx + SLIDER_W - 16; x += 16) {
				sprite(SLIDER_M, Math.min(x, sx + SLIDER_W - 32), y + 5);
			}
			sprite(SLIDER_R, sx + SLIDER_W - 16, y + 5);
			int kx = sx + Math.round((v - s.min) * (SLIDER_W - 16) / (float) Math.max(1, s.max - s.min));
			sprite(KNOB, kx, y + 5);
			hit(sx, Math.max(top, y + 2), SLIDER_W, Math.min(bottom, y + 24) - Math.max(top, y + 2), () -> {
				dragging = s;
				slide(s, Mouse.clickX);
			});
			follows.add(acts.get(acts.size() - 1));
		} else if (s.kind.equals("key")) {
			int cx = CONTENT_R - 10 - CHOICE_W;
			boolean waiting = capturing == s;
			field(cx, y + 3, CHOICE_W, 20);
			String label = waiting ? "Press a key..." : AcademyHotkeys.name(v);
			Fonts.p11Full.renderCenter(JagString.of(clean(label)), x0 + cx + CHOICE_W / 2, y0 + y + 17, waiting ? YELLOW : v == 0 ? MUTED : WHITE, 0);
			hit(cx, Math.max(top, y + 3), CHOICE_W, Math.min(bottom, y + 23) - Math.max(top, y + 3), () -> {
				capturing = capturing == s ? null : s;
				dropFor = null;
			});
		} else {
			int cx = CONTENT_R - 10 - CHOICE_W;
			field(cx, y + 3, CHOICE_W, 20);
			String name = s.choices[Math.max(0, Math.min(s.choices.length - 1, v))];
			int textX = cx + 5;
			if (s.name.equals("Co-pilot's chat colour")) { // a sample of it
				AcademyDraw.fillRect(x0 + cx + 5, y0 + y + 8, 10, 10, AcademyChat.copilotColour);
				textX += 14;
			}
			text(Fonts.p11Full, name, textX, y + 17, WHITE);
			sprite(ARROW, cx + CHOICE_W - 18, y + 5);
			hit(cx, Math.max(top, y + 3), CHOICE_W, Math.min(bottom, y + 23) - Math.max(top, y + 3), () -> {
				if (dropFor == s) {
					dropFor = null;
					return;
				}
				dropFor = s;
				dropX = cx;
				int listH = Math.min(DROP_ROWS, s.choices.length) * DROP_ROW + 2;
				dropY = y + 23 + listH <= H - 6 ? y + 23 : y + 3 - listH; // below the field, else above it
				dropScroll = Math.max(0, Math.min(s.get.getAsInt() - DROP_ROWS / 2, s.choices.length - DROP_ROWS));
			});
		}
	}

	/** The open dropdown's list, over everything; a click anywhere else closes it. */
	private static void dropdown(int mx, int my) {
		Setting s = dropFor;
		int n = Math.min(DROP_ROWS, s.choices.length), h = n * DROP_ROW + 2;
		hit(0, 0, W, H, () -> dropFor = null);
		AcademyDraw.fillRect(x0 + dropX, y0 + dropY, CHOICE_W, h, FIELD);
		AcademyDraw.drawRect(x0 + dropX, y0 + dropY, CHOICE_W, h, BLACK);
		int current = s.get.getAsInt();
		for (int i = 0; i < n; i++) {
			int c = dropScroll + i, ry = dropY + 1 + i * DROP_ROW;
			boolean hover = in(mx, my, dropX + 1, ry, CHOICE_W - 2, DROP_ROW);
			if (hover) {
				AcademyDraw.fillRect(x0 + dropX + 1, y0 + ry, CHOICE_W - 2, DROP_ROW, BOX_OVER);
			}
			text(Fonts.p11Full, s.choices[c], dropX + 6, ry + 13, c == current ? YELLOW : hover ? WHITE : ORANGE);
			hit(dropX + 1, ry, CHOICE_W - 2, DROP_ROW, () -> {
				s.set.accept(c);
				dropFor = null;
				save();
			});
		}
		if (s.choices.length > n) { // more above or below: a thin bar where the list is
			int th = Math.max(8, h * n / s.choices.length), ty = dropY + (h - th) * dropScroll / Math.max(1, s.choices.length - n);
			AcademyDraw.fillRect(x0 + dropX + CHOICE_W - 4, y0 + ty, 3, th, LIGHT);
		}
	}

	/** Up to as many lines of p11 as the text needs within width. */
	private static java.util.List<String> wrap(String s, int width) {
		java.util.List<String> out = new java.util.ArrayList<>();
		StringBuilder line = new StringBuilder();
		for (String word : s.split(" ")) {
			String next = line.length() == 0 ? word : line + " " + word;
			if (line.length() > 0 && Fonts.p11Full.getStringWidth(JagString.of(clean(next))) > width) {
				out.add(line.toString());
				line = new StringBuilder(word);
			} else {
				line = new StringBuilder(next);
			}
		}
		if (line.length() > 0) {
			out.add(line.toString());
		}
		return out;
	}

	private static String clean(String s) {
		return s.replace("<", "(").replace(">", ")");
	}

	private static boolean in(int mx, int my, int x, int y, int w, int h) {
		return mx >= x && my >= y && mx < x + w && my < y + h;
	}

	private static final java.util.Map<Integer, Sprite> sprites = new java.util.HashMap<>();

	/** An OSRS sprite (sprites/osrs) at window x y. */
	static void sprite(int id, int x, int y) {
		Sprite s = sprites.get(id);
		if (s == null) {
			s = SpriteLoader.loadSoftwareSprite(0, InterfaceList.spriteProvider, SpriteLoader.OSRS_BASE + id);
			if (s == null) {
				return;
			}
			sprites.put(id, s);
		}
		AcademyDraw.sprite((SoftwareSprite) s).render(x0 + x, y0 + y);
	}

	/** A value's box: a black edge, a lighter inner top and left, OSRS's field colour. */
	static void field(int x, int y, int w, int h) {
		x += x0;
		y += y0;
		AcademyDraw.fillRect(x, y, w, h, FIELD);
		AcademyDraw.drawRect(x, y, w, h, 0x0c0c0a);
		AcademyDraw.drawHorizontalLine(x + 1, y + 1, w - 2, FIELD_LIGHT);
		AcademyDraw.drawVerticalLine(x + 1, y + 1, h - 2, FIELD_LIGHT);
	}

	/** The search's box: cut corners, a dark edge, a lighter line along its top. */
	private static void searchField(int x, int y, int w, int h) {
		x += x0;
		y += y0;
		AcademyDraw.fillRect(x + 2, y + 1, w - 4, h - 2, SEARCH);
		AcademyDraw.fillRect(x + 1, y + 2, w - 2, h - 4, SEARCH);
		AcademyDraw.drawHorizontalLine(x + 2, y, w - 4, BOX_ON);
		AcademyDraw.drawHorizontalLine(x + 2, y + 1, w - 4, SEARCH_LINE);
		AcademyDraw.drawHorizontalLine(x + 2, y + h - 1, w - 4, SEARCH_LINE);
		AcademyDraw.drawVerticalLine(x, y + 2, h - 4, SEARCH_LINE);
		AcademyDraw.drawVerticalLine(x + w - 1, y + 2, h - 4, SEARCH_LINE);
	}

	static void text(Font f, String s, int x, int y, int colour) {
		f.renderLeft(JagString.of(clean(s)), x0 + x, y0 + y, colour, 0);
	}

	/** OSRS's button: a dark edge with cut corners, a light inner line, the fill. */
	static void bevel(int x, int y, int w, int h, int fill) {
		x += x0;
		y += y0;
		AcademyDraw.fillRect(x + 2, y + 2, w - 4, h - 4, fill);
		AcademyDraw.drawHorizontalLine(x + 2, y, w - 4, DARK);
		AcademyDraw.drawHorizontalLine(x + 2, y + h - 1, w - 4, DARK);
		AcademyDraw.drawVerticalLine(x, y + 2, h - 4, DARK);
		AcademyDraw.drawVerticalLine(x + w - 1, y + 2, h - 4, DARK);
		AcademyDraw.drawHorizontalLine(x + 1, y + 1, 1, DARK);
		AcademyDraw.drawHorizontalLine(x + w - 2, y + 1, 1, DARK);
		AcademyDraw.drawHorizontalLine(x + 1, y + h - 2, 1, DARK);
		AcademyDraw.drawHorizontalLine(x + w - 2, y + h - 2, 1, DARK);
		AcademyDraw.drawHorizontalLine(x + 2, y + 1, w - 4, LIGHT);
		AcademyDraw.drawHorizontalLine(x + 2, y + h - 2, w - 4, LIGHT);
		AcademyDraw.drawVerticalLine(x + 1, y + 2, h - 4, LIGHT);
		AcademyDraw.drawVerticalLine(x + w - 2, y + 2, h - 4, LIGHT);
	}

	static void hit(int x, int y, int w, int h, Runnable act) {
		boxes.add(new int[] {x, y, w, h});
		acts.add(act);
	}

	private AcademySettings() {
	}

	/** Writes academy-settings.json now (a setting changed outside this window: the spell filters). */
	static void persist() {
		save();
	}
}
