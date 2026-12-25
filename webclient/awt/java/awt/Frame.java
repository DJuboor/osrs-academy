package java.awt;

public class Frame extends Window {
	public static final int NORMAL = 0, MAXIMIZED_BOTH = 6;
	private String title = "";

	public Frame() {
	}

	public Frame(String title) {
		this.title = title;
	}

	public String getTitle() {
		return title;
	}

	public void setTitle(String title) {
		this.title = title;
	}

	public void setResizable(boolean resizable) {
	}

	public void setUndecorated(boolean undecorated) {
	}

	public int getExtendedState() {
		return MAXIMIZED_BOTH;
	}

	public void setExtendedState(int state) {
	}
}
