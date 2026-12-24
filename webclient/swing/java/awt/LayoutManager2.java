package java.awt;

public interface LayoutManager2 extends LayoutManager {
	void addLayoutComponent(Component c, Object constraints);

	Dimension maximumLayoutSize(Container target);

	float getLayoutAlignmentX(Container target);

	float getLayoutAlignmentY(Container target);

	void invalidateLayout(Container target);
}
