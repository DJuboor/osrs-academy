package com.jogamp.opengl;

import java.nio.Buffer;
import java.nio.FloatBuffer;

/** The OpenGL the client calls. */
public interface GL2 extends GL {
	void glActiveTexture(int u);
	void glAlphaFunc(int f, float r);
	void glBegin(int m);
	void glBindBuffer(int t, int id);
	void glBindProgramARB(int t, int id);
	void glBindTexture(int t, int id);
	void glBlendFunc(int a, int b);
	void glCallList(int id);
	void glClear(int bits);
	void glClearColor(float r, float g, float b, float a);
	void glClearDepth(double d);
	void glClientActiveTexture(int u);
	void glColorMaterial(int f, int m);
	void glCopyPixels(int x, int y, int w, int h, int k);
	void glCullFace(int f);
	void glDeleteLists(int id, int n);
	void glDepthFunc(int f);
	void glDepthMask(boolean on);
	void glDrawBuffer(int b);
	void glEnd();
	void glEndList();
	void glFogf(int k, float v);
	void glFogi(int k, int v);
	void glFogfv(int k, float[] v, int o);
	void glGenerateMipmap(int t);
	int glGenLists(int n);
	void glHint(int k, int v);
	void glLightf(int l, int k, float v);
	void glLightfv(int l, int k, float[] v, int o);
	void glLineWidth(float w);
	void glLoadIdentity();
	void glMatrixMode(int m);
	void glMultiTexCoord2f(int u, float s, float t);
	void glNewList(int id, int m);
	void glTexCoord2f(float s, float t);
	void glOrtho(double l, double r, double b, double t, double n, double f);
	void glPixelZoom(float x, float y);
	void glPointParameterf(int k, float v);
	void glPointParameterfv(int k, float[] v, int o);
	void glPolygonMode(int f, int m);
	void glPopAttrib();
	void glPopMatrix();
	void glProgramLocalParameter4fARB(int t, int i, float a, float b, float d, float e);
	void glProgramLocalParameter4fvARB(int t, int i, float[] v, int o);
	void glProgramLocalParameter4fvARB(int t, int i, FloatBuffer v);
	void glProgramStringARB(int t, int f, int n, String s);
	void glPushAttrib(int bits);
	void glPushMatrix();
	void glRasterPos2i(int x, int y);
	void glReadBuffer(int b);
	void glRotatef(float a, float x, float y, float z);
	void glScalef(float x, float y, float z);
	void glScissor(int x, int y, int w, int h);
	void glShadeModel(int m);
	void glTexEnvf(int t, int k, float v);
	void glTexEnvi(int t, int k, int v);
	void glTexEnvfv(int t, int k, float[] v, int o);
	void glTexGeni(int c, int k, int v);
	void glTexGenfv(int c, int k, float[] v, int o);
	void glTexParameteri(int t, int k, int v);
	void glTexStorage2D(int t, int levels, int f, int w, int h);
	void glTranslatef(float x, float y, float z);
	void glVertex2f(float x, float y);
	void glViewport(int x, int y, int w, int h);
	void glColor3ub(byte r, byte g, byte b);
	void glColor4ub(byte r, byte g, byte b, byte a);
	void glColor4f(float r, float g, float b, float a);
	void glColor4fv(float[] v, int o);
	void setSwapInterval(int n);
	void glEnable(int k);
	void glDisable(int k);
	boolean glIsEnabled(int k);
	void glEnableClientState(int k);
	void glDisableClientState(int k);
	void glVertexPointer(int n, int t, int stride, long at);
	void glNormalPointer(int t, int stride, long at);
	void glColorPointer(int n, int t, int stride, long at);
	void glTexCoordPointer(int n, int t, int stride, long at);
	void glVertexPointer(int n, int t, int stride, Buffer b);
	void glNormalPointer(int t, int stride, Buffer b);
	void glColorPointer(int n, int t, int stride, Buffer b);
	void glTexCoordPointer(int n, int t, int stride, Buffer b);
	void glInterleavedArrays(int f, int stride, Buffer b);
	void glInterleavedArrays(int f, int stride, long at);
	void glDrawElements(int m, int n, int t, long at);
	void glDrawElements(int m, int n, int t, Buffer b);
	void glBufferData(int t, long n, Buffer b, int use);
	void glBufferSubData(int t, long at, long n, Buffer b);
	void glTexImage1D(int t, int level, int in, int w, int border, int f, int type, Buffer b);
	void glTexImage2D(int t, int level, int in, int w, int h, int border, int f, int type, Buffer b);
	void glTexImage3D(int t, int level, int in, int w, int h, int d, int border, int f, int type, Buffer b);
	void glTexSubImage2D(int t, int level, int x, int y, int w, int h, int f, int type, Buffer b);
	void glDeleteBuffers(int n, int[] ids, int o);
	void glDeleteTextures(int n, int[] ids, int o);
	void glGenBuffers(int n, int[] ids, int o);
	void glGenTextures(int n, int[] ids, int o);
	void glGenProgramsARB(int n, int[] ids, int o);
	void glGetFloatv(int k, float[] v, int o);
	void glGetFloatv(int k, FloatBuffer v);
	void glGetIntegerv(int k, int[] v, int o);
	String glGetString(int k);
	void glLightModelfv(int k, float[] v, int o);
	void glLoadMatrixf(float[] m, int o);
	void glPixelStorei(int k, int v);
	void glDrawPixels(int w, int h, int f, int type, Buffer b);
	void glReadPixels(int x, int y, int w, int h, int f, int type, Buffer b);
	boolean isExtensionAvailable(String name);

	// a Mac's HD off the screen (rt4.AcademyOffscreen), which the page never turns on: here so that it compiles
	default void glGenFramebuffers(int n, int[] ids, int o) {
	}

	default void glGenRenderbuffers(int n, int[] ids, int o) {
	}

	default void glBindFramebuffer(int t, int id) {
	}

	default void glBindRenderbuffer(int t, int id) {
	}

	default void glFramebufferRenderbuffer(int t, int at, int kind, int id) {
	}

	default void glRenderbufferStorage(int t, int f, int w, int h) {
	}

	default void glRenderbufferStorageMultisample(int t, int samples, int f, int w, int h) {
	}

	default void glBlitFramebuffer(int x0, int y0, int x1, int y1, int tx0, int ty0, int tx1, int ty1, int mask, int filter) {
	}

	default int glCheckFramebufferStatus(int t) {
		return 0;
	}

	// HD's interface drawn at the game's own size in Stretched Mode (rt4.AcademyGlUi): no shader here, so it draws as a card without one
	default int glCreateShader(int t) {
		return 0;
	}

	default void glShaderSource(int id, int n, String[] code, java.nio.IntBuffer lengths) {
	}

	default void glCompileShader(int id) {
	}

	default void glDeleteShader(int id) {
	}

	default int glCreateProgram() {
		return 0;
	}

	default void glAttachShader(int program, int shader) {
	}

	default void glLinkProgram(int id) {
	}

	default void glGetProgramiv(int id, int k, int[] v, int o) {
	}

	default void glDeleteProgram(int id) {
	}

	default void glUseProgram(int id) {
	}

	default int glGetUniformLocation(int program, String name) {
		return -1;
	}

	default void glUniform1f(int at, float x) {
	}

	default void glUniform2f(int at, float x, float y) {
	}

	default void glFramebufferTexture2D(int t, int at, int kind, int id, int level) {
	}

	default void glDeleteFramebuffers(int n, int[] ids, int o) {
	}

	default void glDeleteRenderbuffers(int n, int[] ids, int o) {
	}

	default void glBlendFuncSeparate(int a, int b, int c, int d) {
	}

	default void glPixelTransferf(int k, float v) {
	}

	default void glWindowPos2i(int x, int y) {
	}

	default int glGetError() {
		return 0;
	}

	GLContext getContext();
}
