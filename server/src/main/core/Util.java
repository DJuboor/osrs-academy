package core;

import java.util.Calendar;
import java.util.Date;
import java.util.GregorianCalendar;

public class Util {

	/**
	 * Capitalize the first letter of the string
	 * @return Capitalized string
	 */
	public static String capitalize(String name) {
		if (name != null && name.length() != 0) {
			char[] chars = name.toCharArray();
			chars[0] = Character.toUpperCase(chars[0]);
			return new String(chars);
		} else {
			return name;
		}
	}
	
	public static String enumToString(String name) {
		name = name.toLowerCase();
		name = name.replaceAll("_", " ");
		return capitalize(name);
	}

	public static double clamp(double input, double min, double max) {
		return Math.max(Math.min(input, max), min);
	}
	public static int clamp(int input, int min, int max) {
		return Math.max(Math.min(input, max), min);
	}

}
