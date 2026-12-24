package java.time;
public enum DayOfWeek {
	MONDAY, TUESDAY, WEDNESDAY, THURSDAY, FRIDAY, SATURDAY, SUNDAY;

	public String getDisplayName(java.time.format.TextStyle style, java.util.Locale locale) {
		return name().charAt(0) + name().substring(1, 3).toLowerCase();
	}
}
