package java.awt;

public interface LayoutManager {
	void addLayoutComponent(String name, Component c);

	void removeLayoutComponent(Component c);

	Dimension preferredLayoutSize(Container parent);

	Dimension minimumLayoutSize(Container parent);

	void layoutContainer(Container parent);
}
