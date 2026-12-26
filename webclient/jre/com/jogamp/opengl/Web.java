package com.jogamp.opengl;

import java.nio.Buffer;
import java.nio.ByteBuffer;
import java.nio.ByteOrder;
import java.nio.FloatBuffer;
import java.nio.IntBuffer;
import org.teavm.jso.JSBody;
import org.teavm.jso.JSBuffer;
import org.teavm.jso.JSBufferType;

/** The client's OpenGL as the page has it (page/gl.js): calls passed on, arrays and buffers as the browser takes them. */
public final class Web implements GL2 {
	static final Web GL = new Web();
	private static final java.util.Set<String> HAS = new java.util.HashSet<>(java.util.Arrays.asList("GL_ARB_multitexture", "GL_ARB_texture_env_combine",
		"GL_ARB_vertex_buffer_object", "GL_ARB_multisample", "GL_ARB_texture_cube_map", "GL_ARB_vertex_program", "GL_EXT_texture3D"));
	/** What a buffer outside the memory the page sees is copied to, and where in what bytes() returned the bytes are. */
	private static ByteBuffer copy = ByteBuffer.allocateDirect(1 << 20).order(ByteOrder.nativeOrder());
	private static int from, size;
	private final float[] ambient = {0.2F, 0.2F, 0.2F, 1};
	private int row, skipX, skipY;

	private Web() {
	}

	private static ByteBuffer room(int n) {
		if (copy.capacity() < n) {
			copy = ByteBuffer.allocateDirect(Math.max(n, copy.capacity() * 2)).order(ByteOrder.nativeOrder());
		}
		copy.clear();
		return copy;
	}

	private static ByteBuffer bytes(Buffer b) {
		if (b instanceof ByteBuffer) {
			size = b.remaining();
			if (b.isDirect()) {
				from = b.position();
				return (ByteBuffer) b;
			}
			room(size).put(((ByteBuffer) b).duplicate());
		} else {
			size = b.remaining() * 4;
			room(size).asIntBuffer().put(((IntBuffer) b).duplicate());
		}
		from = 0;
		return copy;
	}

	private static RuntimeException loose() {
		return new UnsupportedOperationException("interleaved vertices outside a buffer: the client keeps those in one wherever there is GL_ARB_vertex_buffer_object");
	}

	@Override
	public GL2 getGL2() {
		return this;
	}

	@Override
	public GLContext getContext() {
		return GLContext.getCurrent();
	}

	@Override
	public boolean isExtensionAvailable(String name) {
		return HAS.contains(name);
	}

	@Override
	public String glGetString(int k) {
		return k == 0x1F02 ? "2.1 WebGL" : "WebGL";
	}

	@Override
	public void glGetIntegerv(int k, int[] v, int o) {
		v[o] = k == 0x84E2 ? 3 : k == 0x8871 || k == 0x8872 ? 8 : k == 0x864B ? -1 : k == 0x8D57 ? maxSamples() : 0; // MAX_TEXTURE_UNITS, _COORDS, _IMAGE_UNITS, PROGRAM_ERROR_POSITION, MAX_SAMPLES
	}

	@Override
	public void glGetFloatv(int k, float[] v, int o) {
		System.arraycopy(ambient, 0, v, o, 4); // LIGHT_MODEL_AMBIENT, the one asked for
	}

	@Override
	public void glGetFloatv(int k, FloatBuffer v) {
	}

	@Override
	public void glLightModelfv(int k, float[] v, int o) {
		System.arraycopy(v, o, ambient, 0, 4);
		ambient(v[o], v[o + 1], v[o + 2]);
	}

	@Override
	public void glLoadMatrixf(float[] m, int o) {
		load(m[o], m[o + 1], m[o + 2], m[o + 3], m[o + 4], m[o + 5], m[o + 6], m[o + 7], m[o + 8], m[o + 9], m[o + 10], m[o + 11], m[o + 12], m[o + 13], m[o + 14], m[o + 15]);
	}

	private static void names(int n, int[] ids, int o) {
		for (int i = 0; i < n; i++) {
			ids[o + i] = name(1);
		}
	}

	@Override
	public void glGenBuffers(int n, int[] ids, int o) {
		names(n, ids, o);
	}

	@Override
	public void glGenTextures(int n, int[] ids, int o) {
		names(n, ids, o);
	}

	@Override
	public void glGenProgramsARB(int n, int[] ids, int o) {
		names(n, ids, o);
	}

	@Override
	public void glDeleteBuffers(int n, int[] ids, int o) {
		for (int i = 0; i < n; i++) {
			deleteBuffer(ids[o + i]);
		}
	}

	@Override
	public void glDeleteTextures(int n, int[] ids, int o) {
		for (int i = 0; i < n; i++) {
			deleteTexture(ids[o + i]);
		}
	}

	@Override
	public void glPixelStorei(int k, int v) {
		if (k == 0x0CF2) {
			row = v;
		} else if (k == 0x0CF3) {
			skipY = v;
		} else if (k == 0x0CF4) {
			skipX = v;
		}
	}

	/** Only the box asked for is copied out of the client's picture. */
	@Override
	public void glDrawPixels(int w, int h, int f, int type, Buffer b) {
		int[] px = ((IntBuffer) b).array();
		IntBuffer to = room(w * h * 4).asIntBuffer();
		for (int y = 0; y < h; y++) {
			to.put(px, (skipY + y) * (row == 0 ? w : row) + skipX, w);
		}
		drawPixels(w, h, copy, 0, w * h * 4);
	}

	@Override
	public void glReadPixels(int x, int y, int w, int h, int f, int type, Buffer b) {
		read((ByteBuffer) b, w, h);
	}

	@Override
	public void glActiveTexture(int u) {
		activeTexture(u);
	}

	@Override
	public void glAlphaFunc(int f, float r) {
		alphaRef(r);
	}

	@Override
	public void glBegin(int m) {
		begin(m);
	}

	@Override
	public void glBindBuffer(int t, int id) {
		bindBuffer(t, id);
	}

	@Override
	public void glBindProgramARB(int t, int id) {
	}

	@Override
	public void glBindTexture(int t, int id) {
		bindTexture(t, id);
	}

	@Override
	public void glBlendFunc(int a, int b) {
		blendFunc(a, b);
	}

	@Override
	public void glCallList(int id) {
		callList(id);
	}

	@Override
	public void glClear(int bits) {
		clear(bits);
	}

	@Override
	public void glClearColor(float r, float g, float b, float a) {
		clearColor(r, g, b, a);
	}

	@Override
	public void glClearDepth(double d) {
		clearDepth((float) d);
	}

	@Override
	public void glClientActiveTexture(int u) {
		clientUnit(u);
	}

	@Override
	public void glColorMaterial(int f, int m) {
	}

	@Override
	public void glCopyPixels(int x, int y, int w, int h, int k) {
	}

	@Override
	public void glCullFace(int f) {
		cullFace(f);
	}

	@Override
	public void glDeleteLists(int id, int n) {
		deleteList(id, n);
	}

	@Override
	public void glDepthFunc(int f) {
		depthFunc(f);
	}

	@Override
	public void glDepthMask(boolean on) {
		depthMask(on);
	}

	@Override
	public void glDrawBuffer(int b) {
	}

	@Override
	public void glEnd() {
		end();
	}

	@Override
	public void glEndList() {
		endList();
	}

	@Override
	public void glFogf(int k, float v) {
		fog(k, v, 0, 0);
	}

	@Override
	public void glFogi(int k, int v) {
	}

	@Override
	public void glFogfv(int k, float[] v, int o) {
		fog(k, v[o], v[o + 1], v[o + 2]);
	}

	@Override
	public void glGenerateMipmap(int t) {
		generateMipmap(t);
	}

	@Override
	public int glGenLists(int n) {
		return name(n);
	}

	@Override
	public void glHint(int k, int v) {
	}

	@Override
	public void glLightf(int l, int k, float v) {
		light(l, k, v, 0, 0, 0);
	}

	@Override
	public void glLightfv(int l, int k, float[] v, int o) {
		light(l, k, v[o], v[o + 1], v[o + 2], v[o + 3]);
	}

	@Override
	public void glLineWidth(float w) {
		lineWidth(w);
	}

	@Override
	public void glLoadIdentity() {
		identity();
	}

	@Override
	public void glMatrixMode(int m) {
		matrixMode(m);
	}

	@Override
	public void glMultiTexCoord2f(int u, float s, float t) {
		texCoord(u - 0x84C0, s, t);
	}

	@Override
	public void glNewList(int id, int m) {
		newList(id);
	}

	@Override
	public void glTexCoord2f(float s, float t) {
		texCoord(0, s, t);
	}

	@Override
	public void glOrtho(double l, double r, double b, double t, double n, double f) {
		ortho((float) l, (float) r, (float) b, (float) t, (float) n, (float) f);
	}

	@Override
	public void glPixelZoom(float x, float y) {
		pixelZoom(x, y);
	}

	@Override
	public void glPointParameterf(int k, float v) {
	}

	@Override
	public void glPointParameterfv(int k, float[] v, int o) {
	}

	@Override
	public void glPolygonMode(int f, int m) {
	}

	@Override
	public void glPopAttrib() {
		pop();
	}

	@Override
	public void glPopMatrix() {
		popMatrix();
	}

	@Override
	public void glProgramLocalParameter4fARB(int t, int i, float a, float b, float d, float e) {
		local(i, a, b, d, e);
	}

	@Override
	public void glProgramLocalParameter4fvARB(int t, int i, float[] v, int o) {
		local(i, v[o], v[o + 1], v[o + 2], v[o + 3]);
	}

	@Override
	public void glProgramLocalParameter4fvARB(int t, int i, FloatBuffer v) {
		int o = v.position();
		local(i, v.get(o), v.get(o + 1), v.get(o + 2), v.get(o + 3));
	}

	@Override
	public void glProgramStringARB(int t, int f, int n, String s) {
	}

	@Override
	public void glPushAttrib(int bits) {
		push(bits);
	}

	@Override
	public void glPushMatrix() {
		pushMatrix();
	}

	@Override
	public void glRasterPos2i(int x, int y) {
		rasterPos(x, y);
	}

	@Override
	public void glReadBuffer(int b) {
	}

	@Override
	public void glRotatef(float a, float x, float y, float z) {
		rotate(a, x, y, z);
	}

	@Override
	public void glScalef(float x, float y, float z) {
		scale(x, y, z);
	}

	@Override
	public void glScissor(int x, int y, int w, int h) {
		scissor(x, y, w, h);
	}

	@Override
	public void glShadeModel(int m) {
	}

	@Override
	public void glTexEnvf(int t, int k, float v) {
		texEnv(k, v);
	}

	@Override
	public void glTexEnvi(int t, int k, int v) {
		texEnv(k, v);
	}

	@Override
	public void glTexEnvfv(int t, int k, float[] v, int o) {
		texEnvColor(v[o], v[o + 1], v[o + 2], v[o + 3]);
	}

	@Override
	public void glTexGeni(int c, int k, int v) {
		texGen(c, v);
	}

	@Override
	public void glTexGenfv(int c, int k, float[] v, int o) {
		texGenPlane(c, k, v[o], v[o + 1], v[o + 2], v[o + 3]);
	}

	@Override
	public void glTexParameteri(int t, int k, int v) {
		texParameter(t, k, v);
	}

	@Override
	public void glTexStorage2D(int t, int levels, int f, int w, int h) {
		texStorage(t, levels, w, h);
	}

	@Override
	public void glTranslatef(float x, float y, float z) {
		translate(x, y, z);
	}

	@Override
	public void glVertex2f(float x, float y) {
		vertex(x, y);
	}

	@Override
	public void glViewport(int x, int y, int w, int h) {
		viewport(x, y, w, h);
	}

	@Override
	public void glColor3ub(byte r, byte g, byte b) {
		color(r & 255, g & 255, b & 255, 255);
	}

	@Override
	public void glColor4ub(byte r, byte g, byte b, byte a) {
		color(r & 255, g & 255, b & 255, a & 255);
	}

	@Override
	public void glColor4f(float r, float g, float b, float a) {
		color(r * 255, g * 255, b * 255, a * 255);
	}

	@Override
	public void glColor4fv(float[] v, int o) {
		glColor4f(v[o], v[o + 1], v[o + 2], v[o + 3]);
	}

	@Override
	public void setSwapInterval(int n) {
	}

	@Override
	public void glEnable(int k) {
		enable(k, true);
	}

	@Override
	public void glDisable(int k) {
		enable(k, false);
	}

	@Override
	public boolean glIsEnabled(int k) {
		return isEnabled(k);
	}

	@Override
	public void glEnableClientState(int k) {
		clientState(k, true);
	}

	@Override
	public void glDisableClientState(int k) {
		clientState(k, false);
	}

	@Override
	public void glVertexPointer(int n, int t, int stride, long at) {
		pointer(0, n, t, stride, (int) at);
	}

	@Override
	public void glNormalPointer(int t, int stride, long at) {
		pointer(1, 3, t, stride, (int) at);
	}

	@Override
	public void glColorPointer(int n, int t, int stride, long at) {
		pointer(2, n, t, stride, (int) at);
	}

	@Override
	public void glTexCoordPointer(int n, int t, int stride, long at) {
		pointer(3, n, t, stride, (int) at);
	}

	@Override
	public void glVertexPointer(int n, int t, int stride, Buffer b) {
		pointerTo(0, n, t, stride, b.position(), (ByteBuffer) b, 0, b.limit());
	}

	@Override
	public void glNormalPointer(int t, int stride, Buffer b) {
		pointerTo(1, 3, t, stride, b.position(), (ByteBuffer) b, 0, b.limit());
	}

	@Override
	public void glColorPointer(int n, int t, int stride, Buffer b) {
		pointerTo(2, n, t, stride, b.position(), (ByteBuffer) b, 0, b.limit());
	}

	@Override
	public void glTexCoordPointer(int n, int t, int stride, Buffer b) {
		pointerTo(3, n, t, stride, b.position(), (ByteBuffer) b, 0, b.limit());
	}

	@Override
	public void glInterleavedArrays(int f, int stride, Buffer b) {
		throw loose();
	}

	@Override
	public void glInterleavedArrays(int f, int stride, long at) {
		interleaved(f, stride, (int) at);
	}

	@Override
	public void glDrawElements(int m, int n, int t, long at) {
		drawElements(m, n, t, (int) at);
	}

	@Override
	public void glDrawElements(int m, int n, int t, Buffer b) {
		drawIndices(m, n, t, bytes(b), from, n * 4);
	}

	@Override
	public void glBufferData(int t, long n, Buffer b, int use) {
		bufferData(t, bytes(b), from, (int) n, use);
	}

	@Override
	public void glBufferSubData(int t, long at, long n, Buffer b) {
		bufferData(t, bytes(b), from, (int) n, 0x88E0);
	}

	@Override
	public void glTexImage1D(int t, int level, int in, int w, int border, int f, int type, Buffer b) {
		texImage(t, level, w, 1, 1, f, bytes(b), from, size);
	}

	@Override
	public void glTexImage2D(int t, int level, int in, int w, int h, int border, int f, int type, Buffer b) {
		if (b == null) { // room for a picture that is drawn to
			texStorage(t, 1, w, h);
			return;
		}
		texImage(t, level, w, h, 1, f, bytes(b), from, size);
	}

	@Override
	public void glTexImage3D(int t, int level, int in, int w, int h, int d, int border, int f, int type, Buffer b) {
		texImage(t, level, w, h, d, f, bytes(b), from, size);
	}

	@Override
	public void glTexSubImage2D(int t, int level, int x, int y, int w, int h, int f, int type, Buffer b) {
		texSubImage(t, level, x, y, w, h, bytes(b), from, size);
	}

	// ---- the client's own pictures and shader

	/** A shader's text, and by a program's number the text of the one attached: compiled and linked as one, by the page. */
	private final java.util.Map<Integer, String> code = new java.util.HashMap<>();
	private boolean linked;

	@Override
	public void glGenFramebuffers(int n, int[] ids, int o) {
		names(n, ids, o);
	}

	@Override
	public void glGenRenderbuffers(int n, int[] ids, int o) {
		names(n, ids, o);
	}

	@Override
	public void glBindFramebuffer(int t, int id) {
		bindFramebuffer(t, id);
	}

	@Override
	public void glBindRenderbuffer(int t, int id) {
		bindRenderbuffer(id);
	}

	@Override
	public void glFramebufferRenderbuffer(int t, int at, int kind, int id) {
		framebufferRenderbuffer(t, at, id);
	}

	@Override
	public void glFramebufferTexture2D(int t, int at, int kind, int id, int level) {
		framebufferTexture(t, at, id);
	}

	@Override
	public void glRenderbufferStorage(int t, int f, int w, int h) {
		renderbufferStorage(0, f, w, h);
	}

	@Override
	public void glRenderbufferStorageMultisample(int t, int samples, int f, int w, int h) {
		renderbufferStorage(samples, f, w, h);
	}

	@Override
	public void glBlitFramebuffer(int x0, int y0, int x1, int y1, int tx0, int ty0, int tx1, int ty1, int mask, int filter) {
		blitFramebuffer(x0, y0, x1, y1, tx0, ty0, tx1, ty1, mask, filter);
	}

	@Override
	public int glCheckFramebufferStatus(int t) {
		return framebufferStatus(t);
	}

	@Override
	public void glDeleteFramebuffers(int n, int[] ids, int o) {
		for (int i = 0; i < n; i++) {
			deleteFramebuffer(ids[o + i]);
		}
	}

	@Override
	public void glDeleteRenderbuffers(int n, int[] ids, int o) {
		for (int i = 0; i < n; i++) {
			deleteRenderbuffer(ids[o + i]);
		}
	}

	@Override
	public void glBlendFuncSeparate(int a, int b, int c, int d) {
		blendFuncSeparate(a, b, c, d);
	}

	@Override
	public int glCreateShader(int t) {
		return name(1);
	}

	@Override
	public void glShaderSource(int id, int n, String[] text, java.nio.IntBuffer lengths) {
		code.put(id, String.join("", text));
	}

	@Override
	public void glCompileShader(int id) {
	}

	@Override
	public void glDeleteShader(int id) {
		code.remove(id);
	}

	@Override
	public int glCreateProgram() {
		return name(1);
	}

	@Override
	public void glAttachShader(int program, int shader) {
		code.put(program, code.get(shader));
	}

	@Override
	public void glLinkProgram(int id) {
		linked = linkProgram(id, code.remove(id));
	}

	@Override
	public void glGetProgramiv(int id, int k, int[] v, int o) {
		v[o] = linked ? 1 : 0; // LINK_STATUS, the one asked for, right after the link
	}

	@Override
	public void glDeleteProgram(int id) {
		deleteProgram(id);
	}

	@Override
	public void glUseProgram(int id) {
		useProgram(id);
	}

	@Override
	public int glGetUniformLocation(int program, String name) {
		return uniformAt(program, name);
	}

	@Override
	public void glUniform1f(int at, float x) {
		uniform1f(at, x);
	}

	@Override
	public void glUniform2f(int at, float x, float y) {
		uniform2f(at, x, y);
	}

	// ---- page/gl.js

	@JSBody(params = {"t", "id"}, script = "academyGl.bindFramebuffer(t, id);")
	private static native void bindFramebuffer(int t, int id);

	@JSBody(params = "id", script = "academyGl.bindRenderbuffer(id);")
	private static native void bindRenderbuffer(int id);

	@JSBody(params = {"t", "at", "id"}, script = "academyGl.framebufferRenderbuffer(t, at, id);")
	private static native void framebufferRenderbuffer(int t, int at, int id);

	@JSBody(params = {"t", "at", "id"}, script = "academyGl.framebufferTexture(t, at, id);")
	private static native void framebufferTexture(int t, int at, int id);

	@JSBody(params = {"n", "f", "w", "h"}, script = "academyGl.renderbufferStorage(n, f, w, h);")
	private static native void renderbufferStorage(int n, int f, int w, int h);

	@JSBody(params = {"a", "b", "c", "d", "e", "f", "g", "h", "mask", "filter"}, script = "academyGl.blitFramebuffer(a, b, c, d, e, f, g, h, mask, filter);")
	private static native void blitFramebuffer(int a, int b, int c, int d, int e, int f, int g, int h, int mask, int filter);

	@JSBody(params = "t", script = "return academyGl.framebufferStatus(t);")
	private static native int framebufferStatus(int t);

	@JSBody(params = "id", script = "academyGl.deleteFramebuffer(id);")
	private static native void deleteFramebuffer(int id);

	@JSBody(params = "id", script = "academyGl.deleteRenderbuffer(id);")
	private static native void deleteRenderbuffer(int id);

	@JSBody(script = "return academyGl.maxSamples();")
	private static native int maxSamples();

	@JSBody(params = {"a", "b", "c", "d"}, script = "academyGl.blendFuncSeparate(a, b, c, d);")
	private static native void blendFuncSeparate(int a, int b, int c, int d);

	@JSBody(params = {"id", "source"}, script = "return academyGl.linkProgram(id, source);")
	private static native boolean linkProgram(int id, String source);

	@JSBody(params = "id", script = "academyGl.deleteProgram(id);")
	private static native void deleteProgram(int id);

	@JSBody(params = "id", script = "academyGl.useProgram(id);")
	private static native void useProgram(int id);

	@JSBody(params = {"id", "name"}, script = "return academyGl.uniformAt(id, name);")
	private static native int uniformAt(int id, String name);

	@JSBody(params = {"at", "x"}, script = "academyGl.uniform1f(at, x);")
	private static native void uniform1f(int at, float x);

	@JSBody(params = {"at", "x", "y"}, script = "academyGl.uniform2f(at, x, y);")
	private static native void uniform2f(int at, float x, float y);

	@JSBody(params = "samples", script = "return academyGlOpen(samples);")
	static native boolean open(int samples);

	@JSBody(params = "n", script = "return academyGl.name(n);")
	private static native int name(int n);

	@JSBody(params = "k", script = "return academyGl.isEnabled(k);")
	private static native boolean isEnabled(int k);

	@JSBody(params = {"r", "g", "b"}, script = "academyGl.ambient(r, g, b);")
	private static native void ambient(float r, float g, float b);

	@JSBody(params = "u", script = "academyGl.activeTexture(u);")
	static native void activeTexture(int u);

	@JSBody(params = "r", script = "academyGl.alphaRef(r);")
	static native void alphaRef(float r);

	@JSBody(params = "m", script = "academyGl.begin(m);")
	static native void begin(int m);

	@JSBody(params = {"t", "id"}, script = "academyGl.bindBuffer(t, id);")
	static native void bindBuffer(int t, int id);

	@JSBody(params = {"t", "id"}, script = "academyGl.bindTexture(t, id);")
	static native void bindTexture(int t, int id);

	@JSBody(params = {"a", "b"}, script = "academyGl.blendFunc(a, b);")
	static native void blendFunc(int a, int b);

	@JSBody(params = "id", script = "academyGl.callList(id);")
	static native void callList(int id);

	@JSBody(params = "bits", script = "academyGl.clear(bits);")
	static native void clear(int bits);

	@JSBody(params = {"r", "g", "b", "a"}, script = "academyGl.clearColor(r, g, b, a);")
	static native void clearColor(float r, float g, float b, float a);

	@JSBody(params = "d", script = "academyGl.clearDepth(d);")
	static native void clearDepth(float d);

	@JSBody(params = "u", script = "academyGl.clientUnit(u);")
	static native void clientUnit(int u);

	@JSBody(params = "f", script = "academyGl.cullFace(f);")
	static native void cullFace(int f);

	@JSBody(params = {"id", "n"}, script = "academyGl.deleteList(id, n);")
	static native void deleteList(int id, int n);

	@JSBody(params = "f", script = "academyGl.depthFunc(f);")
	static native void depthFunc(int f);

	@JSBody(params = "on", script = "academyGl.depthMask(on);")
	static native void depthMask(boolean on);

	@JSBody(script = "academyGl.end();")
	static native void end();

	@JSBody(script = "academyGl.endList();")
	static native void endList();

	@JSBody(params = {"k", "a", "b", "d"}, script = "academyGl.fog(k, a, b, d);")
	static native void fog(int k, float a, float b, float d);

	@JSBody(params = "t", script = "academyGl.generateMipmap(t);")
	static native void generateMipmap(int t);

	@JSBody(params = {"l", "k", "a", "b", "d", "e"}, script = "academyGl.light(l, k, a, b, d, e);")
	static native void light(int l, int k, float a, float b, float d, float e);

	@JSBody(params = "w", script = "academyGl.lineWidth(w);")
	static native void lineWidth(float w);

	@JSBody(script = "academyGl.identity();")
	static native void identity();

	@JSBody(params = "m", script = "academyGl.matrixMode(m);")
	static native void matrixMode(int m);

	@JSBody(params = "id", script = "academyGl.newList(id);")
	static native void newList(int id);

	@JSBody(params = {"u", "s", "t"}, script = "academyGl.texCoord(u, s, t);")
	static native void texCoord(int u, float s, float t);

	@JSBody(params = {"l", "r", "b", "t", "n", "f"}, script = "academyGl.ortho(l, r, b, t, n, f);")
	static native void ortho(float l, float r, float b, float t, float n, float f);

	@JSBody(params = {"x", "y"}, script = "academyGl.pixelZoom(x, y);")
	static native void pixelZoom(float x, float y);

	@JSBody(script = "academyGl.pop();")
	static native void pop();

	@JSBody(script = "academyGl.popMatrix();")
	static native void popMatrix();

	@JSBody(params = "bits", script = "academyGl.push(bits);")
	static native void push(int bits);

	@JSBody(script = "academyGl.pushMatrix();")
	static native void pushMatrix();

	@JSBody(params = {"i", "a", "b", "d", "e"}, script = "academyGl.local(i, a, b, d, e);")
	static native void local(int i, float a, float b, float d, float e);

	@JSBody(params = {"x", "y"}, script = "academyGl.rasterPos(x, y);")
	static native void rasterPos(int x, int y);

	@JSBody(params = {"a", "x", "y", "z"}, script = "academyGl.rotate(a, x, y, z);")
	static native void rotate(float a, float x, float y, float z);

	@JSBody(params = {"x", "y", "z"}, script = "academyGl.scale(x, y, z);")
	static native void scale(float x, float y, float z);

	@JSBody(params = {"x", "y", "w", "h"}, script = "academyGl.scissor(x, y, w, h);")
	static native void scissor(int x, int y, int w, int h);

	@JSBody(params = {"k", "v"}, script = "academyGl.texEnv(k, v);")
	static native void texEnv(int k, float v);

	@JSBody(params = {"r", "g", "b", "a"}, script = "academyGl.texEnvColor(r, g, b, a);")
	static native void texEnvColor(float r, float g, float b, float a);

	@JSBody(params = {"c", "v"}, script = "academyGl.texGen(c, v);")
	static native void texGen(int c, int v);

	@JSBody(params = {"c", "k", "a", "b", "d", "e"}, script = "academyGl.texGenPlane(c, k, a, b, d, e);")
	static native void texGenPlane(int c, int k, float a, float b, float d, float e);

	@JSBody(params = {"t", "k", "v"}, script = "academyGl.texParameter(t, k, v);")
	static native void texParameter(int t, int k, int v);

	@JSBody(params = {"t", "levels", "w", "h"}, script = "academyGl.texStorage(t, levels, w, h);")
	static native void texStorage(int t, int levels, int w, int h);

	@JSBody(params = {"x", "y", "z"}, script = "academyGl.translate(x, y, z);")
	static native void translate(float x, float y, float z);

	@JSBody(params = {"x", "y"}, script = "academyGl.vertex(x, y);")
	static native void vertex(float x, float y);

	@JSBody(params = {"x", "y", "w", "h"}, script = "academyGl.viewport(x, y, w, h);")
	static native void viewport(int x, int y, int w, int h);

	@JSBody(params = {"r", "g", "b", "a"}, script = "academyGl.color(r, g, b, a);")
	static native void color(float r, float g, float b, float a);

	@JSBody(params = {"k", "on"}, script = "academyGl.enable(k, on);")
	static native void enable(int k, boolean on);

	@JSBody(params = {"k", "on"}, script = "academyGl.clientState(k, on);")
	static native void clientState(int k, boolean on);

	@JSBody(params = {"what", "n", "t", "stride", "at"}, script = "academyGl.pointer(what, n, t, stride, at);")
	static native void pointer(int what, int n, int t, int stride, int at);

	@JSBody(params = {"f", "stride", "at"}, script = "academyGl.interleaved(f, stride, at);")
	static native void interleaved(int f, int stride, int at);

	@JSBody(params = {"m", "n", "t", "at"}, script = "academyGl.drawElements(m, n, t, at);")
	static native void drawElements(int m, int n, int t, int at);

	@JSBody(params = "id", script = "academyGl.deleteTexture(id);")
	static native void deleteTexture(int id);

	@JSBody(params = "id", script = "academyGl.deleteBuffer(id);")
	static native void deleteBuffer(int id);

	@JSBody(params = {"w", "h"}, script = "academyGl.canvas(w, h);")
	static native void canvas(int w, int h);

	@JSBody(script = "academyGl.show();")
	static native void show();

	@JSBody(script = "academyGl.close();")
	static native void close();

	@JSBody(params = {"a", "b", "c", "d", "e", "f", "g", "h", "i", "j", "k", "l", "m", "n", "o", "p"}, script = "academyGl.load(a, b, c, d, e, f, g, h, i, j, k, l, m, n, o, p);")
	static native void load(float a, float b, float c, float d, float e, float f, float g, float h, float i, float j, float k, float l, float m, float n, float o, float p);

	@JSBody(params = {"m", "n", "t", "b", "from", "size"}, script = "academyGl.drawIndices(m, n, t, b.subarray(from, from + size));")
	private static native void drawIndices(int m, int n, int t, @JSBuffer(JSBufferType.UINT8) ByteBuffer b, int from, int size);

	@JSBody(params = {"what", "n", "t", "stride", "at", "b", "from", "size"}, script = "academyGl.pointerTo(what, n, t, stride, at, b.subarray(from, from + size));")
	private static native void pointerTo(int what, int n, int t, int stride, int at, @JSBuffer(JSBufferType.UINT8) ByteBuffer b, int from, int size);

	@JSBody(params = {"t", "b", "from", "size", "use"}, script = "academyGl.bufferData(t, b.subarray(from, from + size), use);")
	private static native void bufferData(int t, @JSBuffer(JSBufferType.UINT8) ByteBuffer b, int from, int size, int use);

	@JSBody(params = {"t", "level", "w", "h", "d", "f", "b", "from", "size"}, script = "academyGl.texImage(t, level, w, h, d, f, b.subarray(from, from + size));")
	private static native void texImage(int t, int level, int w, int h, int d, int f, @JSBuffer(JSBufferType.UINT8) ByteBuffer b, int from, int size);

	@JSBody(params = {"t", "level", "x", "y", "w", "h", "b", "from", "size"}, script = "academyGl.texSubImage(t, level, x, y, w, h, b.subarray(from, from + size));")
	private static native void texSubImage(int t, int level, int x, int y, int w, int h, @JSBuffer(JSBufferType.UINT8) ByteBuffer b, int from, int size);

	@JSBody(params = {"w", "h", "b", "from", "size"}, script = "academyGl.drawPixels(w, h, b.subarray(from, from + size));")
	private static native void drawPixels(int w, int h, @JSBuffer(JSBufferType.UINT8) ByteBuffer b, int from, int size);

	@JSBody(params = {"b", "w", "h"}, script = "academyGl.read(b.subarray(0, w * h * 4), w, h);")
	private static native void read(@JSBuffer(JSBufferType.UINT8) ByteBuffer b, int w, int h);
}
