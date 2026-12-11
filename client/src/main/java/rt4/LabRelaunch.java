package rt4;

/**
 * academy: AcademyRelaunch under its old name. A client of the old name starts its update's swap as
 * "java -cp client.jar.new rt4.LabRelaunch <pid> <jar> <staged> <command>", so the jar it downloads keeps a class of
 * that name, or the old client would close and nothing would start the new one.
 */
public final class LabRelaunch {
	public static void main(String[] a) {
		AcademyRelaunch.main(a);
	}

	private LabRelaunch() {
	}
}
