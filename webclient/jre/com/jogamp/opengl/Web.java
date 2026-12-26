package com.jogamp.opengl;

import java.nio.Buffer;
import java.nio.ByteBuffer;
import java.nio.ByteOrder;
import java.nio.FloatBuffer;
import java.nio.IntBuffer;
import org.teavm.interop.Address;
import org.teavm.jso.JSBody;
import org.teavm.jso.JSBuffer;
import org.teavm.jso.JSBufferType;
import org.teavm.runtime.heap.Heap;

/** The client's OpenGL as the page has it (page/gl.js): calls passed on, arrays and buffers as the browser takes them. */
public final class Web implements GL2 {
	static final Web GL = new Web();
	/** One text and no set: a set's making may wait, for all TeaVM knows, and then so may every call here. */
	private static final String HAS = " GL_ARB_multitexture GL_ARB_texture_env_combine GL_ARB_vertex_buffer_object GL_ARB_multisample GL_ARB_texture_cube_map GL_ARB_vertex_program GL_EXT_texture3D ";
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
		return HAS.contains(" " + name + " ");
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

	/** Calls are put down here, a number each (gl.js's academyGlRun has the same ones) and what it is given, and the page does
	 *  them together: a frame in a crowd makes 80,000, and going out to the page for each was a fifth of it. */
	private static final int ROOM = 1 << 16;
	private static final Address CALLS = Heap.alloc(ROOM), FULL = CALLS.add(ROOM - 17 * 4);
	private static Address at = CALLS;

	private static void op(int n) {
		if (!at.isLessThan(FULL)) {
			run();
		}
		put(n);
	}

	private static void put(int v) {
		at.putInt(v);
		at = at.add(4);
	}

	private static void put(float v) {
		at.putFloat(v);
		at = at.add(4);
	}

	/** Has the page do what is put down: before anything it is asked, or given a buffer for, and at a frame's end. */
	private static void run() {
		int n = (int) at.diff(CALLS) >> 2;
		at = CALLS;
		if (n > 0 && !run(n)) { // the memory grew, so what the page knew it by is gone
			calls(copy, CALLS.toInt(), ROOM);
			run(n);
		}
	}

	@JSBody(params = "n", script = "return academyGlRun(n);")
	private static native boolean run(int n);

	/** [any]: a buffer in the memory the calls are in. */
	@JSBody(params = {"any", "at", "size"}, script = "academyGlCalls(any.buffer, at, size);")
	private static native void calls(@JSBuffer(JSBufferType.UINT8) ByteBuffer any, int at, int size);

	// what a whole picture is put on the screen with: few a frame, so each goes out by itself, after what is put down

	private static void bindFramebuffer(int t, int id) {
		run();
		bindFramebuffer0(t, id);
	}

	@JSBody(params = {"t", "id"}, script = "academyGl.bindFramebuffer(t, id);")
	private static native void bindFramebuffer0(int t, int id);

	private static void bindRenderbuffer(int id) {
		run();
		bindRenderbuffer0(id);
	}

	@JSBody(params = "id", script = "academyGl.bindRenderbuffer(id);")
	private static native void bindRenderbuffer0(int id);

	private static void framebufferRenderbuffer(int t, int at, int id) {
		run();
		framebufferRenderbuffer0(t, at, id);
	}

	@JSBody(params = {"t", "at", "id"}, script = "academyGl.framebufferRenderbuffer(t, at, id);")
	private static native void framebufferRenderbuffer0(int t, int at, int id);

	private static void framebufferTexture(int t, int at, int id) {
		run();
		framebufferTexture0(t, at, id);
	}

	@JSBody(params = {"t", "at", "id"}, script = "academyGl.framebufferTexture(t, at, id);")
	private static native void framebufferTexture0(int t, int at, int id);

	private static void renderbufferStorage(int n, int f, int w, int h) {
		run();
		renderbufferStorage0(n, f, w, h);
	}

	@JSBody(params = {"n", "f", "w", "h"}, script = "academyGl.renderbufferStorage(n, f, w, h);")
	private static native void renderbufferStorage0(int n, int f, int w, int h);

	private static void blitFramebuffer(int a, int b, int c, int d, int e, int f, int g, int h, int mask, int filter) {
		run();
		blitFramebuffer0(a, b, c, d, e, f, g, h, mask, filter);
	}

	@JSBody(params = {"a", "b", "c", "d", "e", "f", "g", "h", "mask", "filter"}, script = "academyGl.blitFramebuffer(a, b, c, d, e, f, g, h, mask, filter);")
	private static native void blitFramebuffer0(int a, int b, int c, int d, int e, int f, int g, int h, int mask, int filter);

	private static int framebufferStatus(int t) {
		run();
		return framebufferStatus0(t);
	}

	@JSBody(params = "t", script = "return academyGl.framebufferStatus(t);")
	private static native int framebufferStatus0(int t);

	private static void deleteFramebuffer(int id) {
		run();
		deleteFramebuffer0(id);
	}

	@JSBody(params = "id", script = "academyGl.deleteFramebuffer(id);")
	private static native void deleteFramebuffer0(int id);

	private static void deleteRenderbuffer(int id) {
		run();
		deleteRenderbuffer0(id);
	}

	@JSBody(params = "id", script = "academyGl.deleteRenderbuffer(id);")
	private static native void deleteRenderbuffer0(int id);

	private static int maxSamples() {
		run();
		return maxSamples0();
	}

	@JSBody(script = "return academyGl.maxSamples();")
	private static native int maxSamples0();

	private static void blendFuncSeparate(int a, int b, int c, int d) {
		run();
		blendFuncSeparate0(a, b, c, d);
	}

	@JSBody(params = {"a", "b", "c", "d"}, script = "academyGl.blendFuncSeparate(a, b, c, d);")
	private static native void blendFuncSeparate0(int a, int b, int c, int d);

	private static boolean linkProgram(int id, String source) {
		run();
		return linkProgram0(id, source);
	}

	@JSBody(params = {"id", "source"}, script = "return academyGl.linkProgram(id, source);")
	private static native boolean linkProgram0(int id, String source);

	private static void deleteProgram(int id) {
		run();
		deleteProgram0(id);
	}

	@JSBody(params = "id", script = "academyGl.deleteProgram(id);")
	private static native void deleteProgram0(int id);

	private static void useProgram(int id) {
		run();
		useProgram0(id);
	}

	@JSBody(params = "id", script = "academyGl.useProgram(id);")
	private static native void useProgram0(int id);

	private static int uniformAt(int id, String name) {
		run();
		return uniformAt0(id, name);
	}

	@JSBody(params = {"id", "name"}, script = "return academyGl.uniformAt(id, name);")
	private static native int uniformAt0(int id, String name);

	private static void uniform1f(int at, float x) {
		run();
		uniform1f0(at, x);
	}

	@JSBody(params = {"at", "x"}, script = "academyGl.uniform1f(at, x);")
	private static native void uniform1f0(int at, float x);

	private static void uniform2f(int at, float x, float y) {
		run();
		uniform2f0(at, x, y);
	}

	@JSBody(params = {"at", "x", "y"}, script = "academyGl.uniform2f(at, x, y);")
	private static native void uniform2f0(int at, float x, float y);

	@JSBody(params = "samples", script = "return academyGlOpen(samples);")
	static native boolean open(int samples);

	@JSBody(params = "n", script = "return academyGl.name(n);")
	private static native int name(int n);

	private static boolean isEnabled(int k) {
		run();
		return isEnabled0(k);
	}

	@JSBody(params = "k", script = "return academyGl.isEnabled(k);")
	private static native boolean isEnabled0(int k);

	private static void ambient(float r, float g, float b) {
		op(0); put(r); put(g); put(b);
	}

	static void activeTexture(int u) {
		op(1); put(u);
	}

	static void alphaRef(float r) {
		op(2); put(r);
	}

	static void begin(int m) {
		op(3); put(m);
	}

	static void bindBuffer(int t, int id) {
		op(4); put(t); put(id);
	}

	static void bindTexture(int t, int id) {
		op(5); put(t); put(id);
	}

	static void blendFunc(int a, int b) {
		op(6); put(a); put(b);
	}

	static void callList(int id) {
		op(7); put(id);
	}

	static void clear(int bits) {
		op(8); put(bits);
	}

	static void clearColor(float r, float g, float b, float a) {
		op(9); put(r); put(g); put(b); put(a);
	}

	static void clearDepth(float d) {
		op(10); put(d);
	}

	static void clientUnit(int u) {
		op(11); put(u);
	}

	static void cullFace(int f) {
		op(12); put(f);
	}

	static void deleteList(int id, int n) {
		op(13); put(id); put(n);
	}

	static void depthFunc(int f) {
		op(14); put(f);
	}

	static void depthMask(boolean on) {
		op(15); put(on ? 1 : 0);
	}

	static void end() {
		op(16);
	}

	static void endList() {
		op(17);
	}

	static void fog(int k, float a, float b, float d) {
		op(18); put(k); put(a); put(b); put(d);
	}

	static void generateMipmap(int t) {
		op(19); put(t);
	}

	static void light(int l, int k, float a, float b, float d, float e) {
		op(20); put(l); put(k); put(a); put(b); put(d); put(e);
	}

	static void lineWidth(float w) {
		op(21); put(w);
	}

	static void identity() {
		op(22);
	}

	static void matrixMode(int m) {
		op(23); put(m);
	}

	static void newList(int id) {
		op(24); put(id);
	}

	static void texCoord(int u, float s, float t) {
		op(25); put(u); put(s); put(t);
	}

	static void ortho(float l, float r, float b, float t, float n, float f) {
		op(26); put(l); put(r); put(b); put(t); put(n); put(f);
	}

	static void pixelZoom(float x, float y) {
		op(27); put(x); put(y);
	}

	static void pop() {
		op(28);
	}

	static void popMatrix() {
		op(29);
	}

	static void push(int bits) {
		op(30); put(bits);
	}

	static void pushMatrix() {
		op(31);
	}

	static void local(int i, float a, float b, float d, float e) {
		op(32); put(i); put(a); put(b); put(d); put(e);
	}

	static void rasterPos(int x, int y) {
		op(33); put(x); put(y);
	}

	static void rotate(float a, float x, float y, float z) {
		op(34); put(a); put(x); put(y); put(z);
	}

	static void scale(float x, float y, float z) {
		op(35); put(x); put(y); put(z);
	}

	static void scissor(int x, int y, int w, int h) {
		op(36); put(x); put(y); put(w); put(h);
	}

	static void texEnv(int k, float v) {
		op(37); put(k); put(v);
	}

	static void texEnvColor(float r, float g, float b, float a) {
		op(38); put(r); put(g); put(b); put(a);
	}

	static void texGen(int c, int v) {
		op(39); put(c); put(v);
	}

	static void texGenPlane(int c, int k, float a, float b, float d, float e) {
		op(40); put(c); put(k); put(a); put(b); put(d); put(e);
	}

	static void texParameter(int t, int k, int v) {
		op(41); put(t); put(k); put(v);
	}

	static void texStorage(int t, int levels, int w, int h) {
		op(42); put(t); put(levels); put(w); put(h);
	}

	static void translate(float x, float y, float z) {
		op(43); put(x); put(y); put(z);
	}

	static void vertex(float x, float y) {
		op(44); put(x); put(y);
	}

	static void viewport(int x, int y, int w, int h) {
		op(45); put(x); put(y); put(w); put(h);
	}

	static void color(float r, float g, float b, float a) {
		op(46); put(r); put(g); put(b); put(a);
	}

	static void enable(int k, boolean on) {
		op(47); put(k); put(on ? 1 : 0);
	}

	static void clientState(int k, boolean on) {
		op(48); put(k); put(on ? 1 : 0);
	}

	static void pointer(int what, int n, int t, int stride, int at) {
		op(49); put(what); put(n); put(t); put(stride); put(at);
	}

	static void interleaved(int f, int stride, int at) {
		op(50); put(f); put(stride); put(at);
	}

	static void drawElements(int m, int n, int t, int at) {
		op(51); put(m); put(n); put(t); put(at);
	}

	static void deleteTexture(int id) {
		op(52); put(id);
	}

	static void deleteBuffer(int id) {
		op(53); put(id);
	}

	static void canvas(int w, int h) {
		run();
		canvas0(w, h);
	}

	@JSBody(params = {"w", "h"}, script = "academyGl.canvas(w, h);")
	private static native void canvas0(int w, int h);

	static void show() {
		run();
		show0();
	}

	@JSBody(script = "academyGl.show();")
	private static native void show0();

	static void close() {
		run();
		close0();
	}

	@JSBody(script = "academyGl.close();")
	private static native void close0();

	static void load(float a, float b, float c, float d, float e, float f, float g, float h, float i, float j, float k, float l, float m, float n, float o, float p) {
		op(54); put(a); put(b); put(c); put(d); put(e); put(f); put(g); put(h); put(i); put(j); put(k); put(l); put(m); put(n); put(o); put(p);
	}

	private static void drawIndices(int m, int n, int t, ByteBuffer b, int from, int size) {
		run();
		drawIndices0(m, n, t, b, from, size);
	}

	@JSBody(params = {"m", "n", "t", "b", "from", "size"}, script = "academyGl.drawIndices(m, n, t, b.subarray(from, from + size));")
	private static native void drawIndices0(int m, int n, int t, @JSBuffer(JSBufferType.UINT8) ByteBuffer b, int from, int size);

	private static void pointerTo(int what, int n, int t, int stride, int at, ByteBuffer b, int from, int size) {
		run();
		pointerTo0(what, n, t, stride, at, b, from, size);
	}

	@JSBody(params = {"what", "n", "t", "stride", "at", "b", "from", "size"}, script = "academyGl.pointerTo(what, n, t, stride, at, b.subarray(from, from + size));")
	private static native void pointerTo0(int what, int n, int t, int stride, int at, @JSBuffer(JSBufferType.UINT8) ByteBuffer b, int from, int size);

	private static void bufferData(int t, ByteBuffer b, int from, int size, int use) {
		run();
		bufferData0(t, b, from, size, use);
	}

	@JSBody(params = {"t", "b", "from", "size", "use"}, script = "academyGl.bufferData(t, b.subarray(from, from + size), use);")
	private static native void bufferData0(int t, @JSBuffer(JSBufferType.UINT8) ByteBuffer b, int from, int size, int use);

	private static void texImage(int t, int level, int w, int h, int d, int f, ByteBuffer b, int from, int size) {
		run();
		texImage0(t, level, w, h, d, f, b, from, size);
	}

	@JSBody(params = {"t", "level", "w", "h", "d", "f", "b", "from", "size"}, script = "academyGl.texImage(t, level, w, h, d, f, b.subarray(from, from + size));")
	private static native void texImage0(int t, int level, int w, int h, int d, int f, @JSBuffer(JSBufferType.UINT8) ByteBuffer b, int from, int size);

	private static void texSubImage(int t, int level, int x, int y, int w, int h, ByteBuffer b, int from, int size) {
		run();
		texSubImage0(t, level, x, y, w, h, b, from, size);
	}

	@JSBody(params = {"t", "level", "x", "y", "w", "h", "b", "from", "size"}, script = "academyGl.texSubImage(t, level, x, y, w, h, b.subarray(from, from + size));")
	private static native void texSubImage0(int t, int level, int x, int y, int w, int h, @JSBuffer(JSBufferType.UINT8) ByteBuffer b, int from, int size);

	private static void drawPixels(int w, int h, ByteBuffer b, int from, int size) {
		run();
		drawPixels0(w, h, b, from, size);
	}

	@JSBody(params = {"w", "h", "b", "from", "size"}, script = "academyGl.drawPixels(w, h, b.subarray(from, from + size));")
	private static native void drawPixels0(int w, int h, @JSBuffer(JSBufferType.UINT8) ByteBuffer b, int from, int size);

	private static void read(ByteBuffer b, int w, int h) {
		run();
		read0(b, w, h);
	}

	@JSBody(params = {"b", "w", "h"}, script = "academyGl.read(b.subarray(0, w * h * 4), w, h);")
	private static native void read0(@JSBuffer(JSBufferType.UINT8) ByteBuffer b, int w, int h);
}
