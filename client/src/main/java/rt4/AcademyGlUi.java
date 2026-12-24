package rt4;

import com.jogamp.opengl.GL;
import com.jogamp.opengl.GL2;

/**
 * academy: Stretched Mode's interface in HD. The 3D world is drawn at the screen's own resolution, but the interface's
 * sprites, letters and lines are made for whole pixels: drawn straight onto the enlarged picture they come out uneven,
 * with stray rows of the next letter or item under them. So everything drawn over the world goes to a picture of the
 * game's own size first, pixel for pixel as unstretched, and that is laid over the world enlarged as software's Stretched
 * Mode enlarges its frame ("sharp bilinear", AcademySharpStretch: a solid middle to each pixel, a thin blended edge).
 *
 * The frame: [begin], what is drawn before the world; [world], the scene on the screen itself; [over], what goes on top;
 * [end], the two put together. Models on the interface keep HD's smoothing in the picture, letters and lines never have
 * any. A card that can't make the picture draws as before ([failed]).
 */
final class AcademyGlUi {
	private static final String ENLARGE =
		"uniform sampler2D ui;\n"
		+ "uniform vec2 size;\n" // the picture's, in game pixels
		+ "uniform float k;\n" // the whole number at or above the scale
		+ "void main() {\n"
		+ "  vec2 cell = floor(gl_TexCoord[0].xy), centre = gl_TexCoord[0].xy - cell - 0.5;\n"
		+ "  float range = 0.5 - 0.5 / k;\n"
		+ "  vec2 f = (centre - clamp(centre, -range, range)) * k + 0.5;\n"
		+ "  gl_FragColor = texture2D(ui, (cell + f) / size);\n"
		+ "}\n";

	private static boolean on, failed; // on: drawing goes to the picture now
	private static int width, height, samples;
	private static int drawTo, readFrom, texture, colour, depth; // drawTo: smoothed; readFrom: [texture], what is laid over the world
	private static int program, sizeAt, kAt;

	private AcademyGlUi() {
	}

	/** Screen pixels to one of the game's where drawing goes now: 1 on the picture. */
	static double scale() {
		return on ? 1.0 : GameShell.canvasScale;
	}

	/** Where the game's bottom edge is from the screen's, in screen pixels: the scaled height is up to a game pixel too tall, cut off at the bottom as in software. */
	static int bottom() {
		return on ? 0 : bottom(screenHeight(), GlRenderer.canvasHeight, GameShell.canvasScale);
	}

	static int bottom(int screen, int game, double scale) {
		return Math.min(0, screen - (int) (game * scale + 0.5));
	}

	/** The canvas on screen, in its own pixels (a high-DPI screen's included); a Mac's picture (AcademyOffscreen) has the whole of the game. */
	static int screenWidth() {
		return AcademyOffscreen.ON ? AcademyOffscreen.size(GlRenderer.canvasWidth) : (int) (AcademyStretch.shownW(GlRenderer.canvasWidth) * GameShell.canvasScale / AcademyStretch.scale + 0.5);
	}

	static int screenHeight() {
		return AcademyOffscreen.ON ? AcademyOffscreen.size(GlRenderer.canvasHeight) : (int) (AcademyStretch.shownH(GlRenderer.canvasHeight) * GameShell.canvasScale / AcademyStretch.scale + 0.5);
	}

	/** A frame begins. */
	static void begin() {
		if (GlRenderer.enabled) {
			over();
		}
	}

	/** The scene is next: what was drawn so far goes under it, and drawing back to the screen. */
	static void world() {
		end();
	}

	/** What is drawn from here on goes over what the screen has. */
	static void over() {
		if (on || failed || GameShell.canvasScale == 1.0 || !make()) {
			return;
		}
		GL2 gl = GlRenderer.gl;
		gl.glBindFramebuffer(GL.GL_FRAMEBUFFER, drawTo);
		on = true;
		GlRenderer.targetChanged();
		boolean scissor = gl.glIsEnabled(GL.GL_SCISSOR_TEST);
		gl.glDisable(GL.GL_SCISSOR_TEST);
		GlRenderer.enableDepthMask();
		gl.glClear(GL.GL_COLOR_BUFFER_BIT | GL.GL_DEPTH_BUFFER_BIT); // to see-through black
		if (scissor) {
			gl.glEnable(GL.GL_SCISSOR_TEST);
		}
		blend(gl);
	}

	/** The game's blending, with the picture's own see-through kept right for laying it over the world. */
	static void blend(GL2 gl) {
		if (on) {
			gl.glBlendFuncSeparate(GL.GL_SRC_ALPHA, GL.GL_ONE_MINUS_SRC_ALPHA, GL.GL_ONE, GL.GL_ONE_MINUS_SRC_ALPHA);
		} else {
			gl.glBlendFunc(GL.GL_SRC_ALPHA, GL.GL_ONE_MINUS_SRC_ALPHA);
		}
	}

	/** The picture, if drawing goes to it, laid over the screen; drawing goes to the screen from here. */
	static void end() {
		if (!on) {
			return;
		}
		GL2 gl = GlRenderer.gl;
		boolean scissor = gl.glIsEnabled(GL.GL_SCISSOR_TEST);
		gl.glDisable(GL.GL_SCISSOR_TEST);
		if (drawTo != readFrom) {
			gl.glBindFramebuffer(GL2.GL_READ_FRAMEBUFFER, drawTo);
			gl.glBindFramebuffer(GL2.GL_DRAW_FRAMEBUFFER, readFrom);
			gl.glBlitFramebuffer(0, 0, width, height, 0, 0, width, height, GL.GL_COLOR_BUFFER_BIT, GL.GL_NEAREST);
		}
		screen(gl);
		GlRenderer.begin2DReplace();
		GlRenderer.setTextureId(texture);
		int w = screenWidth(), h = screenHeight();
		double s = GameShell.canvasScale;
		gl.glViewport(0, 0, w, h);
		gl.glDisable(GL2.GL_ALPHA_TEST);
		gl.glBlendFunc(GL.GL_ONE, GL.GL_ONE_MINUS_SRC_ALPHA); // the picture's colours are multiplied by its alpha already
		gl.glUseProgram(program);
		gl.glUniform2f(sizeAt, width, height);
		gl.glUniform1f(kAt, (float) Math.ceil(s - 1e-6));
		float right = (float) (w / s), top = height, bottom = (float) (height - h / s);
		gl.glBegin(GL2.GL_TRIANGLE_FAN);
		corner(gl, right, top, width, height);
		corner(gl, 0, top, 0, height);
		corner(gl, 0, bottom, 0, 0);
		corner(gl, right, bottom, width, 0);
		gl.glEnd();
		gl.glUseProgram(0);
		blend(gl);
		gl.glEnable(GL2.GL_ALPHA_TEST);
		if (scissor) {
			gl.glEnable(GL.GL_SCISSOR_TEST);
		}
		GlRenderer.targetChanged();
	}

	/** A corner of the screen (in the flat view's units, 0 to [x], 0 to [y]) and the game pixel shown there. */
	private static void corner(GL2 gl, float u, float v, int x, int y) {
		gl.glTexCoord2f(u, v);
		gl.glVertex2f(x, y);
	}

	private static void screen(GL2 gl) {
		gl.glBindFramebuffer(GL.GL_FRAMEBUFFER, AcademyOffscreen.ON ? AcademyOffscreen.screen() : gl.getContext().getDefaultDrawFramebuffer());
		on = false;
		GlRenderer.targetChanged();
	}

	/** The picture, the game's size; false when the card can't. */
	private static boolean make() {
		int w = GlRenderer.canvasWidth, h = GlRenderer.canvasHeight;
		if (drawTo != 0 && w == width && h == height) {
			return true;
		}
		if (w <= 0 || h <= 0) {
			return false;
		}
		GL2 gl = GlRenderer.gl;
		free(gl);
		width = w;
		height = h;
		try {
			while (gl.glGetError() != GL.GL_NO_ERROR) {
				// one from before is not the picture's
			}
			if (program == 0) {
				program = program(gl);
			}
			int[] id = new int[1];
			gl.glGenTextures(1, id, 0);
			texture = id[0];
			GlRenderer.setTextureId(texture);
			gl.glTexImage2D(GL.GL_TEXTURE_2D, 0, GL.GL_RGBA8, w, h, 0, GL.GL_RGBA, GL.GL_UNSIGNED_BYTE, null);
			gl.glTexParameteri(GL.GL_TEXTURE_2D, GL.GL_TEXTURE_MIN_FILTER, GL.GL_LINEAR);
			gl.glTexParameteri(GL.GL_TEXTURE_2D, GL.GL_TEXTURE_MAG_FILTER, GL.GL_LINEAR);
			gl.glTexParameteri(GL.GL_TEXTURE_2D, GL.GL_TEXTURE_WRAP_S, GL.GL_CLAMP_TO_EDGE);
			gl.glTexParameteri(GL.GL_TEXTURE_2D, GL.GL_TEXTURE_WRAP_T, GL.GL_CLAMP_TO_EDGE);
			GlRenderer.setTextureId(-1);
			int[] most = new int[1];
			gl.glGetIntegerv(GL2.GL_MAX_SAMPLES, most, 0);
			samples = GlRenderer.arbMultisampleSupported ? Math.min(most[0], Preferences.antiAliasingMode * 4) : 0;
			gl.glGenFramebuffers(1, id, 0);
			readFrom = id[0];
			gl.glBindFramebuffer(GL.GL_FRAMEBUFFER, readFrom);
			gl.glFramebufferTexture2D(GL.GL_FRAMEBUFFER, GL.GL_COLOR_ATTACHMENT0, GL.GL_TEXTURE_2D, texture, 0);
			if (samples > 1) {
				whole(gl);
				gl.glGenFramebuffers(1, id, 0);
				drawTo = id[0];
				gl.glBindFramebuffer(GL.GL_FRAMEBUFFER, drawTo);
				colour = buffer(gl, GL.GL_RGBA8, GL.GL_COLOR_ATTACHMENT0);
			} else {
				drawTo = readFrom;
			}
			depth = buffer(gl, GL.GL_DEPTH_COMPONENT24, GL.GL_DEPTH_ATTACHMENT);
			whole(gl);
			int error = gl.glGetError();
			if (error != GL.GL_NO_ERROR) {
				throw new IllegalStateException("GL error " + error);
			}
			return true;
		} catch (RuntimeException e) {
			System.err.println("HD: Stretched Mode's interface is drawn straight onto the screen: " + e);
			failed = true;
			free(gl);
			return false;
		} finally {
			screen(gl);
		}
	}

	private static int buffer(GL2 gl, int format, int attachment) {
		int[] id = new int[1];
		gl.glGenRenderbuffers(1, id, 0);
		gl.glBindRenderbuffer(GL.GL_RENDERBUFFER, id[0]);
		if (samples > 1) {
			gl.glRenderbufferStorageMultisample(GL.GL_RENDERBUFFER, samples, format, width, height);
		} else {
			gl.glRenderbufferStorage(GL.GL_RENDERBUFFER, format, width, height);
		}
		gl.glFramebufferRenderbuffer(GL.GL_FRAMEBUFFER, attachment, GL.GL_RENDERBUFFER, id[0]);
		return id[0];
	}

	private static void whole(GL2 gl) {
		int state = gl.glCheckFramebufferStatus(GL.GL_FRAMEBUFFER);
		if (state != GL.GL_FRAMEBUFFER_COMPLETE) {
			throw new IllegalStateException("framebuffer " + state);
		}
	}

	private static int program(GL2 gl) {
		int shader = gl.glCreateShader(GL2.GL_FRAGMENT_SHADER);
		gl.glShaderSource(shader, 1, new String[] {ENLARGE}, null);
		gl.glCompileShader(shader);
		int made = gl.glCreateProgram();
		gl.glAttachShader(made, shader);
		gl.glLinkProgram(made);
		gl.glDeleteShader(shader);
		int[] ok = new int[1];
		gl.glGetProgramiv(made, GL2.GL_LINK_STATUS, ok, 0);
		if (ok[0] == 0) {
			gl.glDeleteProgram(made);
			throw new IllegalStateException("shader");
		}
		sizeAt = gl.glGetUniformLocation(made, "size");
		kAt = gl.glGetUniformLocation(made, "k");
		return made; // its texture is unit 0's, a uniform's first value
	}

	private static void free(GL2 gl) {
		if (texture != 0) {
			GlRenderer.setTextureId(-1);
			gl.glDeleteTextures(1, new int[] {texture}, 0);
		}
		if (readFrom != 0) {
			gl.glDeleteFramebuffers(1, new int[] {readFrom}, 0);
		}
		if (drawTo != 0 && drawTo != readFrom) {
			gl.glDeleteFramebuffers(1, new int[] {drawTo}, 0);
		}
		if (colour != 0) {
			gl.glDeleteRenderbuffers(1, new int[] {colour}, 0);
		}
		if (depth != 0) {
			gl.glDeleteRenderbuffers(1, new int[] {depth}, 0);
		}
		texture = readFrom = drawTo = colour = depth = 0;
	}

	/** The renderer's session is over, and all it held with it. */
	static void quit() {
		texture = readFrom = drawTo = colour = depth = program = 0;
		on = failed = false;
	}
}
