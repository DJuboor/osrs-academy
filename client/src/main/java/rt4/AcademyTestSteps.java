package rt4;

import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

/**
 * academy: a Beta test's step results and notes: each step has its own pass, nit or fail and a note.
 * The corner test box (AcademyTests) marks a step; a nit or a fail opens the Test notes side panel at that step's notes if
 * the panel is shut, or only switches its chip if it is open. The outcome follows from the steps: any fail is a fail,
 * otherwise any nit is a pass with nits, otherwise a pass. Submit sends every step's result and note in one go.
 */
public final class AcademyTestSteps {
	public static final int NONE = 0, PASS = 1, NIT = 2, FAIL = 3;
	static final String[] NAMES = {"", "pass", "nit", "fail"};
	/** A note holds at most this many characters (the world's limit). */
	public static final int NOTE_MAX = 4000;

	/** What marking a step asks of the side panel. */
	public enum Panel { NOTHING, OPEN, SWITCH }

	public final int issue;
	public final String title;
	public final List<String> steps;
	private final int[] results;
	private final String[] notes;
	private int chosen;

	public AcademyTestSteps(int issue, String title, List<String> steps) {
		this.issue = issue;
		this.title = title;
		this.steps = steps;
		this.results = new int[steps.size()];
		this.notes = new String[steps.size()];
		java.util.Arrays.fill(notes, "");
	}

	public int size() {
		return steps.size();
	}

	public int result(int step) {
		return results[step];
	}

	public String note(int step) {
		return notes[step];
	}

	public void setNote(int step, String note) {
		notes[step] = note == null ? "" : note.length() > NOTE_MAX ? note.substring(0, NOTE_MAX) : note;
	}

	/** The step the panel shows. */
	public int chosen() {
		return chosen;
	}

	public void choose(int step) {
		if (step >= 0 && step < results.length) {
			chosen = step;
		}
	}

	/**
	 * Marks [step] with [result]. A nit or a fail chooses the step for its note: the panel opens there when it is shut
	 * ([panelOpen] false), or switches to that step's chip when it is open. A pass asks nothing of the panel.
	 */
	public Panel mark(int step, int result, boolean panelOpen) {
		results[step] = result;
		if (result != NIT && result != FAIL) {
			return Panel.NOTHING;
		}
		chosen = step;
		return panelOpen ? Panel.SWITCH : Panel.OPEN;
	}

	/** Every step has a result: Submit can send. */
	public boolean complete() {
		for (int r : results) {
			if (r == NONE) {
				return false;
			}
		}
		return true;
	}

	/** "fail" when any step failed, else "nit" when any has a nit, else "pass"; null until every step has a result. */
	public String outcome() {
		if (!complete()) {
			return null;
		}
		int worst = PASS;
		for (int r : results) {
			worst = Math.max(worst, r);
		}
		return NAMES[worst];
	}

	/** The request's steps: each {result, note}. */
	public List<Map<String, Object>> body() {
		List<Map<String, Object>> out = new ArrayList<>();
		for (int i = 0; i < results.length; i++) {
			Map<String, Object> m = new LinkedHashMap<>();
			m.put("result", NAMES[results[i]]);
			m.put("note", notes[i]);
			out.add(m);
		}
		return out;
	}
}
