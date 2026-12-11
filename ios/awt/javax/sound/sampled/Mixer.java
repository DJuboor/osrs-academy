package javax.sound.sampled;

public interface Mixer extends Line {
	class Info {
		private final String name;

		protected Info(String name) {
			this.name = name;
		}

		public String getName() {
			return name;
		}
	}
}
