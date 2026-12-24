package javax.swing.event;

import javax.swing.text.Document;

public interface DocumentEvent {
	final class EventType {
		public static final EventType INSERT = new EventType("INSERT"), REMOVE = new EventType("REMOVE"), CHANGE = new EventType("CHANGE");
		private final String name;

		private EventType(String name) {
			this.name = name;
		}

		@Override
		public String toString() {
			return name;
		}
	}

	int getOffset();

	int getLength();

	Document getDocument();

	EventType getType();
}
