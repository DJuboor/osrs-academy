package rt4;

/**
 * academy: All Settings → World: the world's preset and its dials (server/data/academy/presets.json), read from and
 * written to the orb's /api/world/preset (GlobalJsonConfig.orbUrl, https). Anyone sees what is in force; a world owner (world.owners) picks a preset, steps
 * any live dial, and applies it now (the game's update countdown) or at the next restart. A preset with changed dials
 * shows as its own tab, Custom (the base preset plus the changes); an owner's saved choice can be dropped for the
 * world's deploy default; every Apply goes through a confirm first. The table, labels and values all come from the
 * world; the client keeps no copy. A world owner's first login to a world whose preset came only from its deploy
 * config opens this panel once.
 */
final class AcademyWorld {
	private static final int TOP = AcademySettings.CONTENT_Y + 6, INFO = TOP + 26, LIST = INFO + 28, FOOT = AcademySettings.CONTENT_B - 44;
	private static final int ROWS = (FOOT - LIST) / AcademySettings.ROW;

	static int scroll;
	private static java.util.Map<String, Object> table; // presets.json as the world has it
	private static String inForce, chosen, status, error;
	private static java.util.Map<String, Object> overrides = new java.util.LinkedHashMap<>(), edits = new java.util.LinkedHashMap<>();
	private static boolean restartPending, fromConfig, ownerSet;
	private static volatile boolean busy;
	private static String confirm; // the confirm popup's action, CONFIRM_APPLY or CONFIRM_RESET; null while it's shut
	private static final String CONFIRM_APPLY = "apply", CONFIRM_RESET = "reset";
	static final String CUSTOM = "(custom)"; // the Custom tab's key, never a preset's
	private static String customBase; // the Custom tab: this preset plus customEdits (no tab while customEdits is empty)
	private static java.util.Map<String, Object> customEdits = new java.util.LinkedHashMap<>();
	private static String hoverAbout;
	private static boolean checkedFirstLaunch;

	// ---- the world's side ----

	/** GET the preset, the table and the overrides in force; edits restart from them. */
	static void fetch() {
		if (busy) {
			return;
		}
		busy = true;
		status = "Loading the world's settings...";
		new Thread(() -> {
			try {
				java.net.HttpURLConnection c = open("GET");
				if (c.getResponseCode() != 200) {
					throw new java.io.IOException("HTTP " + c.getResponseCode());
				}
				load(read(c.getInputStream()));
				java.util.Map<String, Object> staff = staff();
				owners = owners(staff);
				reports = reports(staff);
				error = null;
				status = null;
			} catch (Exception e) {
				error = "World settings unavailable (" + e.getMessage() + ")";
				status = null;
			} finally {
				busy = false;
			}
		}, "academy-world").start();
	}

	/** GET's answer: the table and what is in force; the view starts from it (the Custom tab when overrides are in force). */
	static void load(java.util.Map<String, Object> m) throws java.io.IOException {
		if (!(m.get("table") instanceof java.util.Map) || !(m.get("preset") instanceof String)) {
			throw new java.io.IOException("no preset table");
		}
		table = map(m.get("table"));
		inForce = (String) m.get("preset");
		overrides = m.get("overrides") instanceof java.util.Map ? map(m.get("overrides")) : new java.util.LinkedHashMap<>();
		restartPending = Boolean.TRUE.equals(m.get("restartPending"));
		fromConfig = "config".equals(m.get("source"));
		ownerSet = "owner".equals(m.get("source"));
		undo();
	}

	/** A POST's body besides the account: the base preset and the changed dials, or the return to the world default. */
	static java.util.Map<String, Object> request(boolean reset, boolean restart) {
		java.util.Map<String, Object> body = new java.util.LinkedHashMap<>();
		if (reset) {
			body.put("reset", true);
		} else {
			body.put("preset", chosen);
			java.util.Map<String, Object> typed = new java.util.LinkedHashMap<>();
			for (java.util.Map.Entry<String, Object> e : edits.entrySet()) {
				Object v = e.getValue();
				typed.put(e.getKey(), v instanceof Double && (Double) v == Math.rint((Double) v) ? (Object) ((Double) v).longValue() : v);
			}
			body.put("overrides", typed);
		}
		body.put("restart", restart);
		return body;
	}

	/** POST what the confirm popup confirmed (the chosen preset and edits, or the reset); restart now or at the next restart. */
	private static void apply(boolean restart) {
		boolean reset = CONFIRM_RESET.equals(confirm);
		confirm = null;
		busy = true;
		status = "Saving...";
		java.util.Map<String, Object> body = new java.util.LinkedHashMap<>();
		body.put("username", Player.usernameInput.toString());
		body.putAll(request(reset, restart));
		String json = new com.google.gson.Gson().toJson(body);
		new Thread(() -> {
			try {
				java.net.HttpURLConnection c = open("POST");
				AcademySession.signLogin(c);
				c.setDoOutput(true);
				c.setRequestProperty("Content-Type", "application/json");
				c.getOutputStream().write(json.getBytes("UTF-8"));
				int code = c.getResponseCode();
				java.util.Map<String, Object> m = read(code < 400 ? c.getInputStream() : c.getErrorStream());
				if (code != 200 || !Boolean.TRUE.equals(m.get("ok"))) {
					error = m.get("error") instanceof String ? (String) m.get("error") : "Not saved (HTTP " + code + ")";
					status = null;
					return;
				}
				if (reset) {
					ownerSet = false; // what's in force stays until the restart, which starts from the deploy default
				} else {
					inForce = chosen;
					overrides = new java.util.LinkedHashMap<>(edits);
					fromConfig = false;
					ownerSet = true;
				}
				restartPending = !(m.get("restartIn") instanceof Number);
				error = null;
				String saved = reset ? "Back to the world default." : "Saved.";
				status = m.get("restartIn") instanceof Number ? saved + " The world restarts in " + ((Number) m.get("restartIn")).intValue() + " s." : saved + " It applies at the next restart.";
			} catch (Exception e) {
				error = "Not saved (" + e.getMessage() + ")";
				status = null;
			} finally {
				busy = false;
			}
		}, "academy-world").start();
	}

	/** The world's owners, lower case: the accounts that may change its settings. The world tells only an owner ([staff]). */
	private static java.util.Set<String> owners = java.util.Collections.emptySet();

	/**
	 * POST /api/world/staff with this login's session key and secret, never the password, and only
	 * when the world has told this client its player is an owner: the world answers an owner with the owners, staff and
	 * reports (null here otherwise, as when the request can't be sent: it goes only over https).
	 */
	private static java.util.Map<String, Object> staff() {
		try {
			if (!AcademySession.owner() || Player.usernameInput == null) {
				return null;
			}
			java.util.Map<String, Object> body = new java.util.LinkedHashMap<>();
			body.put("username", Player.usernameInput.toString());
			java.net.HttpURLConnection c = open("/api/world/staff", "POST");
			AcademySession.signLogin(c);
			c.setDoOutput(true);
			c.setRequestProperty("Content-Type", "application/json");
			c.getOutputStream().write(new com.google.gson.Gson().toJson(body).getBytes("UTF-8"));
			return c.getResponseCode() == 200 ? read(c.getInputStream()) : null;
		} catch (Exception e) {
			return null;
		}
	}

	/** The latest Report Abuse reports, newest first ({time, reporter, target, rule, muted}), as the world tells an owner. */
	private static java.util.List<java.util.Map<String, Object>> reports = java.util.Collections.emptyList();
	/** The owner's Reports view, shown in place of the dials. */
	static boolean showReports;

	static java.util.List<java.util.Map<String, Object>> reports(java.util.Map<String, Object> m) {
		java.util.List<java.util.Map<String, Object>> out = new java.util.ArrayList<>();
		if (m != null && m.get("reports") instanceof java.util.List) {
			for (Object o : (java.util.List<?>) m.get("reports")) {
				if (o instanceof java.util.Map) {
					out.add(map(o));
				}
			}
		}
		return out;
	}

	/** One report as a row: "11-11 21:04  reporter -> target: rule (muted)". */
	static String reportLine(java.util.Map<String, Object> r) {
		String t = str(r, "time");
		String when = t.length() >= 16 ? t.substring(5, 10) + " " + t.substring(11, 16) : t;
		return when + "  " + str(r, "reporter") + " -> " + str(r, "target") + ": " + str(r, "rule") + (Boolean.TRUE.equals(r.get("muted")) ? " (muted)" : "");
	}

	static java.util.Set<String> owners(java.util.Map<String, Object> m) {
		java.util.Set<String> out = new java.util.HashSet<>();
		if (m != null && m.get("owners") instanceof java.util.List) {
			for (Object o : (java.util.List<?>) m.get("owners")) {
				out.add(String.valueOf(o).trim().toLowerCase());
			}
		}
		return out;
	}

	/** Whether the account logged in is one of the world's owners (world.owners), who alone may change its settings. */
	static boolean owner() {
		JagString name = Player.usernameInput;
		return name != null && owners.contains(name.toString().trim().toLowerCase());
	}

	private static java.net.HttpURLConnection open(String method) throws java.io.IOException {
		return open("/api/world/preset", method);
	}

	private static java.net.HttpURLConnection open(String path, String method) throws java.io.IOException {
		java.net.URL url = new java.net.URL(GlobalJsonConfig.orbUrl() + path);
		boolean loopback = url.getHost().equals("127.0.0.1") || url.getHost().equals("localhost");
		if (method.equals("POST") && !url.getProtocol().equals("https") && !loopback) {
			throw new java.io.IOException("not sent: an owner's login goes only over https");
		}
		java.net.HttpURLConnection c = (java.net.HttpURLConnection) url.openConnection();
		if (c instanceof javax.net.ssl.HttpsURLConnection && tls() != null) {
			((javax.net.ssl.HttpsURLConnection) c).setSSLSocketFactory(tls());
		}
		c.setRequestMethod(method);
		c.setConnectTimeout(2000);
		c.setReadTimeout(5000);
		return c;
	}

	private static javax.net.ssl.SSLSocketFactory tls;

	/**
	 * A private host's names carry a private CA, which macOS's keychain trusts and Java's own store doesn't: on a Mac, trust Java's
	 * CAs and the keychain's together (elsewhere Java's default). The keychain's alone left a friend's Mac, which has no
	 * private CA, without the public root its ts.net address needs.
	 */
	private static javax.net.ssl.SSLSocketFactory tls() {
		if (tls == null && System.getProperty("os.name", "").startsWith("Mac")) {
			try {
				java.security.KeyStore keychain = java.security.KeyStore.getInstance("KeychainStore");
				keychain.load(null, null);
				javax.net.ssl.TrustManagerFactory tmf = javax.net.ssl.TrustManagerFactory.getInstance(javax.net.ssl.TrustManagerFactory.getDefaultAlgorithm());
				tmf.init(trustStore(keychain));
				javax.net.ssl.SSLContext ctx = javax.net.ssl.SSLContext.getInstance("TLS");
				ctx.init(null, tmf.getTrustManagers(), null);
				tls = ctx.getSocketFactory();
			} catch (Exception e) {
				System.err.println("keychain trust not loaded: " + e);
			}
		}
		return tls;
	}

	/** Java's default trust anchors with [extra]'s certificates added (as keychain-<alias>). */
	static java.security.KeyStore trustStore(java.security.KeyStore extra) throws java.security.GeneralSecurityException, java.io.IOException {
		javax.net.ssl.TrustManagerFactory defaults = javax.net.ssl.TrustManagerFactory.getInstance(javax.net.ssl.TrustManagerFactory.getDefaultAlgorithm());
		defaults.init((java.security.KeyStore) null);
		java.security.KeyStore ks = java.security.KeyStore.getInstance(java.security.KeyStore.getDefaultType());
		ks.load(null, null);
		int i = 0;
		for (javax.net.ssl.TrustManager tm : defaults.getTrustManagers()) {
			if (tm instanceof javax.net.ssl.X509TrustManager) {
				for (java.security.cert.X509Certificate c : ((javax.net.ssl.X509TrustManager) tm).getAcceptedIssuers()) {
					ks.setCertificateEntry("java-" + i++, c);
				}
			}
		}
		for (String alias : java.util.Collections.list(extra.aliases())) {
			if (extra.isCertificateEntry(alias)) {
				ks.setCertificateEntry("keychain-" + alias, extra.getCertificate(alias));
			}
		}
		return ks;
	}

	private static java.util.Map<String, Object> read(java.io.InputStream in) throws java.io.IOException {
		if (in == null) {
			return new java.util.LinkedHashMap<>();
		}
		try (java.io.Reader r = new java.io.InputStreamReader(AcademyHttp.capped(in), "UTF-8")) {
			java.util.Map<String, Object> m = map(new com.google.gson.Gson().fromJson(r, Object.class));
			return m == null ? new java.util.LinkedHashMap<>() : m;
		}
	}

	@SuppressWarnings("unchecked")
	private static java.util.Map<String, Object> map(Object o) {
		return o instanceof java.util.Map ? (java.util.Map<String, Object>) o : null;
	}

	/** A world owner's first login to a world set only by its deploy config: open this panel once. */
	static void firstLaunch() {
		if (checkedFirstLaunch || client.gameState != 30) {
			return;
		}
		if (table == null) {
			if (error == null) {
				fetch();
			} else {
				checkedFirstLaunch = true;
			}
			return;
		}
		checkedFirstLaunch = true;
		if (!owner()) {
			return; // only a world owner sets the world up
		}
		String world = GlobalJsonConfig.orbUrl();
		if (fromConfig && !AcademySettings.worldsSetUp.contains(world)) {
			AcademySettings.worldsSetUp.add(world);
			AcademySettings.showWorld();
		}
	}

	// ---- the dials ----

	private static java.util.Map<String, Object> dials() {
		return map(table.get("dials"));
	}

	private static java.util.Map<String, Object> presets() {
		return map(table.get("presets"));
	}

	private static Object presetValue(String preset, String dial) {
		java.util.Map<String, Object> p = map(presets().get(preset));
		java.util.Map<String, Object> d = p == null ? null : map(p.get("dials"));
		return d == null ? null : d.get(dial);
	}

	private static Object value(String dial) {
		return edits.containsKey(dial) ? edits.get(dial) : presetValue(chosen, dial);
	}

	/** A tab: a preset as the table has it, or CUSTOM (its base preset plus its changed dials). */
	static void choose(String tab) {
		if (tab.equals(CUSTOM)) {
			chosen = customBase;
			edits = customEdits;
		} else {
			chosen = tab;
			edits = new java.util.LinkedHashMap<>();
		}
		confirm = null;
	}

	/** Back to what is in force: its preset's tab, or the Custom tab when it has overrides. */
	static void undo() {
		chosen = customBase = inForce;
		edits = customEdits = new java.util.LinkedHashMap<>(overrides);
		confirm = null;
	}

	/** The tabs: the presets, then Custom while it holds changes. */
	static java.util.List<String> tabs() {
		java.util.List<String> tabs = new java.util.ArrayList<>(presets().keySet());
		if (!customEdits.isEmpty()) {
			tabs.add(CUSTOM);
		}
		return tabs;
	}

	/** The tab shown: Custom once any dial differs from the chosen preset. */
	static String shown() {
		return edits.isEmpty() ? chosen : CUSTOM;
	}

	/** The tab in force (marked *): the preset, or Custom when the overrides are what Custom holds; null if neither tab shows it. */
	static String inForceTab() {
		if (overrides.isEmpty()) {
			return inForce;
		}
		return inForce.equals(customBase) && overrides.equals(customEdits) ? CUSTOM : null;
	}

	static boolean dirty() {
		return !chosen.equals(inForce) || !edits.equals(overrides);
	}

	/** One step up or down a dial: on/off flips; a number moves along a 1-1.5-2-2.5-3-4-5-7.5 ladder joined with every preset's value. */
	static void step(String dial, int dir) {
		Object v = value(dial), next;
		if (v instanceof Boolean) {
			next = !(Boolean) v;
		} else if (v instanceof Number) {
			java.util.TreeSet<Double> ladder = new java.util.TreeSet<>();
			ladder.add(0.0);
			for (double scale = 0.01; scale <= 1e6; scale *= 10) {
				for (double b : new double[] {1, 1.5, 2, 2.5, 3, 4, 5, 7.5}) {
					ladder.add(Math.round(b * scale * 1000) / 1000.0);
				}
			}
			for (String p : presets().keySet()) {
				if (presetValue(p, dial) instanceof Number) {
					ladder.add(((Number) presetValue(p, dial)).doubleValue());
				}
			}
			if (dial.equals("tick_ms")) {
				ladder.removeIf(t -> t > 600 || t < 50); // never slower than the real game's
			}
			double d = ((Number) v).doubleValue();
			Double n = dir > 0 ? ladder.higher(d) : ladder.lower(d);
			if (n == null) {
				return;
			}
			next = n;
		} else {
			return;
		}
		Object base = presetValue(chosen, dial);
		if (same(next, base)) {
			edits.remove(dial);
		} else {
			edits.put(dial, next);
		}
		if (!edits.isEmpty()) { // a changed preset is the Custom tab's now
			customBase = chosen;
			customEdits = edits;
		}
	}

	private static boolean same(Object a, Object b) {
		return a instanceof Number && b instanceof Number ? ((Number) a).doubleValue() == ((Number) b).doubleValue() : java.util.Objects.equals(a, b);
	}

	private static String format(Object v, String unit) {
		if (v instanceof Boolean) {
			return (Boolean) v ? "on" : "off";
		}
		if (!(v instanceof Number)) {
			return "?";
		}
		double d = ((Number) v).doubleValue();
		String n = d == Math.rint(d) ? String.format("%,d", (long) d) : new java.math.BigDecimal(d).round(new java.math.MathContext(3)).stripTrailingZeros().toPlainString();
		switch (unit == null ? "" : unit) {
			case "x":
				return "x" + n;
			case "ms":
				return n + " ms";
			case "hours":
				return n + " h";
			case "1 in N":
				return d == 0 ? "none" : "1 in " + n;
			case "per input":
				return n + " each";
			default:
				return n;
		}
	}

	private static String label(String key) {
		java.util.Map<String, Object> p = map(presets().get(key));
		return p != null && p.get("label") instanceof String ? (String) p.get("label") : key;
	}

	private static String str(java.util.Map<String, Object> m, String key) {
		return m != null && m.get(key) instanceof String ? (String) m.get(key) : "";
	}

	// ---- drawing, in AcademySettings' window coordinates ----

	static void draw() {
		int lx = AcademySettings.CONTENT_X + 8, right = AcademySettings.CONTENT_R - 8;
		if (table == null) {
			AcademySettings.text(Fonts.p12Full, error != null ? error : "Loading the world's settings...", lx, 76, error != null ? AcademySettings.MUTED : AcademySettings.WHITE);
			if (error != null) {
				button(right - 60, 84, 60, "Retry", AcademyWorld::fetch);
			}
			return;
		}
		boolean admin = owner(); // the world's owners (world.owners), not game administrators
		// the presets
		java.util.List<String> keys = tabs();
		String shown = shown(), forced = inForceTab();
		int bw = (right - lx - 4 * (keys.size() - 1)) / Math.max(1, keys.size());
		for (int i = 0; i < keys.size(); i++) {
			String k = keys.get(i);
			int bx = lx + i * (bw + 4);
			AcademySettings.bevel(bx, TOP, bw, 22, k.equals(shown) ? AcademySettings.BOX_ON : AcademySettings.BOX);
			String name = (k.equals(CUSTOM) ? "Custom" : label(k)) + (k.equals(forced) ? " *" : "");
			Fonts.p12Full.renderCenter(JagString.of(name), AcademySettings.x0() + bx + bw / 2, AcademySettings.y0() + TOP + 16, k.equals(shown) ? AcademySettings.WHITE : AcademySettings.ORANGE, 0);
			if (admin) {
				AcademySettings.hit(bx, TOP, bw, 22, () -> choose(k));
			}
		}
		// what the hovered dial does, else what the shown tab is
		String what = edits.isEmpty() ? str(map(presets().get(chosen)), "about") : "Custom: " + label(chosen) + " with " + changes() + " (in yellow).";
		String about = hoverAbout != null ? hoverAbout : what + (shown.equals(forced) ? "  (* in force)" : "");
		wrap(about, lx, INFO + 10, admin ? right - lx - 100 : right - lx, AcademySettings.MUTED);
		hoverAbout = null;
		if (admin) { // the owner's Report Abuse list, in place of the dials
			button(right - 92, INFO - 2, 92, showReports ? "Settings" : "Reports (" + reports.size() + ")", () -> {
				showReports = !showReports;
				scroll = 0;
			});
			if (showReports) {
				drawReports(lx, right);
				footer(lx, right, admin);
				return;
			}
		}
		// the dials
		java.util.List<String> names = new java.util.ArrayList<>(dials().keySet());
		scroll = Math.max(0, Math.min(scroll, names.size() - ROWS));
		for (int i = scroll; i < Math.min(names.size(), scroll + ROWS); i++) {
			int y = LIST + (i - scroll) * AcademySettings.ROW;
			SoftwareRaster.fillRect(AcademySettings.x0() + AcademySettings.CONTENT_X, AcademySettings.y0() + y, AcademySettings.CONTENT_R - AcademySettings.CONTENT_X, AcademySettings.ROW, i % 2 == 0 ? AcademySettings.ROW_A : AcademySettings.ROW_B);
			dial(names.get(i), y, admin);
		}
		if (names.size() > ROWS) { // OSRS's scrollbar beside the dials
			AcademyScrollbar.render(scroll * AcademySettings.ROW, names.size() * AcademySettings.ROW, AcademySettings.x0() + AcademySettings.CONTENT_R, AcademySettings.y0() + LIST, ROWS * AcademySettings.ROW);
		}
		footer(lx, right, admin);
		if (confirm != null) {
			popup();
		}
	}

	private static String changes() {
		return edits.size() == 1 ? "1 change" : edits.size() + " changes";
	}

	/** The shown tab in words: a preset's name, or Custom with its base and how many dials it changes. */
	private static String summary() {
		return edits.isEmpty() ? label(chosen) : "Custom (" + label(chosen) + " with " + changes() + ")";
	}

	/** The confirm before any Apply: a small window over the settings window, which takes every click until it closes. */
	private static void popup() {
		int w = 300, h = 132, x = (AcademySettings.W - w) / 2, y = (AcademySettings.H - h) / 2 + 10;
		SoftwareRaster.setClip(AcademySettings.x0(), AcademySettings.y0(), AcademySettings.x0() + AcademySettings.W, AcademySettings.y0() + AcademySettings.H);
		SoftwareRaster.fillRectAlpha(AcademySettings.x0(), AcademySettings.y0(), AcademySettings.W, AcademySettings.H, 0, 128);
		AcademySettings.hit(0, 0, AcademySettings.W, AcademySettings.H, () -> {
		});
		AcademySettings.bevel(x, y, w, h, AcademySettings.PANEL);
		boolean reset = CONFIRM_RESET.equals(confirm);
		boolean newPreset = !chosen.equals(inForce);
		String title = reset ? "Return to the world default?" : "Apply " + summary() + "?";
		Fonts.b12Full.renderCenter(JagString.of(title), AcademySettings.x0() + x + w / 2, AcademySettings.y0() + y + 20, AcademySettings.ORANGE, 0);
		String what = reset ? "The world goes back to the preset its deploy config names, without the saved changes. " : newPreset ? "It replaces " + label(inForce) + ". " : "";
		wrap(what + "This changes the world's settings for every account on it. Characters, banks and prices keep what they've earned.", x + 10, y + 40, w - 20, AcademySettings.WHITE, 4);
		button(x + 8, y + h - 28, 64, "Cancel", () -> confirm = null);
		button(x + w - 200, y + h - 28, 96, "Next restart", () -> apply(false));
		button(x + w - 100, y + h - 28, 92, "Restart now", () -> apply(true));
	}

	private static void dial(String key, int y, boolean admin) {
		java.util.Map<String, Object> d = map(dials().get(key));
		boolean live = d == null || !Boolean.FALSE.equals(d.get("live"));
		boolean over = edits.containsKey(key);
		int lx = AcademySettings.CONTENT_X + 8, right = AcademySettings.CONTENT_R - 8, cx = right - 120;
		String label = str(d, "label") + (live ? "" : " (planned)");
		AcademySettings.text(Fonts.p12Full, label, lx, y + 18, live ? AcademySettings.ORANGE : AcademySettings.MUTED);
		String v = format(value(key), str(d, "unit"));
		AcademySettings.field(cx + 22, y + 3, 76, 20);
		Fonts.p11Full.renderCenter(JagString.of(v), AcademySettings.x0() + cx + 60, AcademySettings.y0() + y + 17, !live ? AcademySettings.MUTED : over ? AcademySettings.YELLOW : AcademySettings.WHITE, 0);
		if (admin && live) {
			AcademySettings.bevel(cx, y + 3, 20, 20, AcademySettings.BOX);
			Fonts.p12Full.renderCenter(JagString.of("<lt>"), AcademySettings.x0() + cx + 10, AcademySettings.y0() + y + 18, AcademySettings.ORANGE, 0);
			AcademySettings.bevel(right - 20, y + 3, 20, 20, AcademySettings.BOX);
			Fonts.p12Full.renderCenter(JagString.of("<gt>"), AcademySettings.x0() + right - 10, AcademySettings.y0() + y + 18, AcademySettings.ORANGE, 0);
			AcademySettings.hit(cx, y, 22, AcademySettings.ROW, () -> step(key, -1));
			AcademySettings.hit(right - 22, y, 22, AcademySettings.ROW, () -> step(key, 1));
		}
		int mx = Mouse.lastMouseX - AcademySettings.x0(), my = Mouse.lastMouseY - AcademySettings.y0();
		if (mx >= lx && mx < cx && my >= y && my < y + AcademySettings.ROW) {
			hoverAbout = str(d, "about");
		}
	}

	/** The reports, one a row, newest first; the dials' scrollbar and stripes. */
	private static void drawReports(int lx, int right) {
		if (reports.isEmpty()) {
			AcademySettings.text(Fonts.p12Full, "No reports.", lx, LIST + 18, AcademySettings.MUTED);
			return;
		}
		scroll = Math.max(0, Math.min(scroll, reports.size() - ROWS));
		for (int i = scroll; i < Math.min(reports.size(), scroll + ROWS); i++) {
			int y = LIST + (i - scroll) * AcademySettings.ROW;
			SoftwareRaster.fillRect(AcademySettings.x0() + AcademySettings.CONTENT_X, AcademySettings.y0() + y, AcademySettings.CONTENT_R - AcademySettings.CONTENT_X, AcademySettings.ROW, i % 2 == 0 ? AcademySettings.ROW_A : AcademySettings.ROW_B);
			wrap(reportLine(reports.get(i)), lx, y + 17, right - lx, AcademySettings.WHITE, 1);
		}
		if (reports.size() > ROWS) {
			AcademyScrollbar.render(scroll * AcademySettings.ROW, reports.size() * AcademySettings.ROW, AcademySettings.x0() + AcademySettings.CONTENT_R, AcademySettings.y0() + LIST, ROWS * AcademySettings.ROW);
		}
	}

	private static void footer(int lx, int right, boolean admin) {
		SoftwareRaster.drawHorizontalLine(AcademySettings.x0() + AcademySettings.CONTENT_X, AcademySettings.y0() + FOOT, AcademySettings.CONTENT_R + 16 - AcademySettings.CONTENT_X, AcademySettings.GROOVE);
		SoftwareRaster.drawHorizontalLine(AcademySettings.x0() + AcademySettings.CONTENT_X, AcademySettings.y0() + FOOT + 1, AcademySettings.CONTENT_R + 16 - AcademySettings.CONTENT_X, AcademySettings.BLACK);
		String summary = summary();
		String line = error != null ? error : status != null ? status : !admin ? "In force: " + summary + ". Only the world's owner can change it." : !dirty() ? "In force: " + summary + (restartPending ? ". A saved change waits for a restart." : ".") : summary + ", not applied yet.";
		wrap(line, lx, FOOT + 14, admin && !busy ? right - lx - 148 : right - lx, error != null ? AcademySettings.ORANGE : AcademySettings.WHITE);
		if (admin && !busy && dirty()) {
			button(right - 132, FOOT + 8, 64, "Undo", () -> {
				undo();
				error = null;
				status = null;
			});
			button(right - 64, FOOT + 8, 64, "Apply...", () -> {
				confirm = CONFIRM_APPLY;
				error = null;
				status = null;
			});
		} else if (admin && !busy && ownerSet) { // the owner's saved choice: drop it for the deploy config's
			button(right - 140, FOOT + 8, 140, "Return to world default", () -> {
				confirm = CONFIRM_RESET;
				error = null;
				status = null;
			});
		}
	}

	private static void button(int x, int y, int w, String text, Runnable act) {
		AcademySettings.bevel(x, y, w, 20, AcademySettings.BOX);
		Fonts.p12Full.renderCenter(JagString.of(text), AcademySettings.x0() + x + w / 2, AcademySettings.y0() + y + 15, AcademySettings.ORANGE, 0);
		AcademySettings.hit(x, y, w, 20, act);
	}

	/** Up to two lines of p11 within width, the second cut with "..." if it runs over. */
	private static void wrap(String s, int x, int y, int width, int colour) {
		wrap(s, x, y, width, colour, 2);
	}

	/** Up to max lines of p11 within width, the last cut with "..." if it runs over. */
	private static void wrap(String s, int x, int y, int width, int colour, int max) {
		String[] words = s.split(" ");
		StringBuilder line = new StringBuilder();
		int lines = 0;
		for (int i = 0; i < words.length; i++) {
			String next = line.length() == 0 ? words[i] : line + " " + words[i];
			if (line.length() > 0 && Fonts.p11Full.getStringWidth(JagString.of(next)) > width) {
				if (lines == max - 1) {
					AcademySettings.text(Fonts.p11Full, line + "...", x, y + lines * 13, colour);
					return;
				}
				AcademySettings.text(Fonts.p11Full, line.toString(), x, y + lines * 13, colour);
				lines++;
				line = new StringBuilder(words[i]);
			} else {
				line = new StringBuilder(next);
			}
		}
		AcademySettings.text(Fonts.p11Full, line.toString(), x, y + lines * 13, colour);
	}

	private AcademyWorld() {
	}
}
