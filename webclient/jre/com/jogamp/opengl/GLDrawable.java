package com.jogamp.opengl;

public interface GLDrawable {
	void setRealized(boolean on);

	GLContext createContext(GLContext shared);

	void swapBuffers();
}
