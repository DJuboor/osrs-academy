package java.awt;

public class RenderingHints {
	public static class Key {
		Key() {
		}
	}

	public static final Key KEY_INTERPOLATION = new Key(), KEY_ANTIALIASING = new Key(), KEY_TEXT_ANTIALIASING = new Key(), KEY_RENDERING = new Key(), KEY_STROKE_CONTROL = new Key(), KEY_FRACTIONALMETRICS = new Key(), KEY_ALPHA_INTERPOLATION = new Key(), KEY_COLOR_RENDERING = new Key(), KEY_DITHERING = new Key();
	public static final Object VALUE_INTERPOLATION_BILINEAR = "bilinear", VALUE_INTERPOLATION_NEAREST_NEIGHBOR = "nearest", VALUE_INTERPOLATION_BICUBIC = "bicubic";
	public static final Object VALUE_ANTIALIAS_ON = "on", VALUE_ANTIALIAS_OFF = "off", VALUE_ANTIALIAS_DEFAULT = "default", VALUE_TEXT_ANTIALIAS_ON = "text on", VALUE_TEXT_ANTIALIAS_OFF = "text off", VALUE_TEXT_ANTIALIAS_GASP = "text gasp", VALUE_TEXT_ANTIALIAS_DEFAULT = "text default", VALUE_RENDER_QUALITY = "quality", VALUE_RENDER_SPEED = "speed";
	public static final Object VALUE_STROKE_PURE = "pure", VALUE_STROKE_NORMALIZE = "normalize", VALUE_STROKE_DEFAULT = "stroke default", VALUE_FRACTIONALMETRICS_ON = "fractional on", VALUE_FRACTIONALMETRICS_OFF = "fractional off";

	public RenderingHints(Key key, Object value) {
	}

	public Object put(Object key, Object value) {
		return null;
	}
}
