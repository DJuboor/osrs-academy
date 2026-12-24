package javax.swing;

import java.awt.Component;
import java.util.ArrayList;
import java.util.IdentityHashMap;
import java.util.List;
import java.util.Map;

/** Components in layers, the higher over the lower. */
public class JLayeredPane extends JComponent {
	public static final Integer DEFAULT_LAYER = 0, PALETTE_LAYER = 100, MODAL_LAYER = 200, POPUP_LAYER = 300, DRAG_LAYER = 400;
	private final Map<Component, Integer> layers = new IdentityHashMap<>();

	@Override
	protected void put(Component c, Object layer, int index) {
		int l = layer instanceof Integer ? (Integer) layer : 0;
		layers.put(c, l);
		super.put(c, layer instanceof Integer ? null : layer, spot(l, index, c));
	}

	@Override
	public void remove(Component c) {
		super.remove(c);
		layers.remove(c);
	}

	public int getLayer(Component c) {
		return layers.getOrDefault(c, 0);
	}

	/** Where among all the children the [index]th of layer [l] goes, without [but] itself. */
	private int spot(int l, int index, Component but) {
		int above = 0, in = 0;
		for (Component c : getComponents()) {
			if (c != but) {
				above += getLayer(c) > l ? 1 : 0;
				in += getLayer(c) == l ? 1 : 0;
			}
		}
		return above + (index < 0 || index > in ? in : index);
	}

	public void setLayer(Component c, int layer) {
		setLayer(c, layer, -1);
	}

	public void setLayer(Component c, int layer, int index) {
		layers.put(c, layer);
		if (c.getParent() == this) {
			setComponentZOrder(c, spot(layer, index, c));
		}
	}

	public int getPosition(Component c) {
		int n = 0;
		for (Component o : getComponents()) {
			if (o == c) {
				return n;
			}
			n += getLayer(o) == getLayer(c) ? 1 : 0;
		}
		return -1;
	}

	public Component[] getComponentsInLayer(int layer) {
		List<Component> in = new ArrayList<>();
		for (Component c : getComponents()) {
			if (getLayer(c) == layer) {
				in.add(c);
			}
		}
		return in.toArray(new Component[0]);
	}
}
