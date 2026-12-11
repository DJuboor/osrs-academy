package soot.toolkits.scalar;

import java.util.ArrayDeque;
import java.util.ArrayList;
import java.util.BitSet;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import soot.Local;
import soot.Unit;
import soot.Value;
import soot.ValueBox;
import soot.toolkits.graph.UnitGraph;

/**
 * academy: the compiler's reaching definitions on bit sets, in place of soot's own class of this name (hash sets, and ten
 * minutes a pass on the client's 27 KB script interpreter, a dozen passes a build). The answer for a local used at a unit
 * is the same set: soot's version drops a definition where its local is dead, and a definition that reaches a use is
 * live all the way there. -Dacademy.soot.check=N compares the two on every method of at most N units (the original kept
 * under the name XmartLocalDefs by the build) and fails the compile on a difference.
 */
public class SmartLocalDefs implements LocalDefs {
	private static final int CHECK = Integer.getInteger("academy.soot.check", 0);
	private final UnitGraph graph;
	private final Map<Unit, Integer> index = new HashMap<>();
	private final Unit[] units;
	private final BitSet[] out; // by unit: the defining units (as indices) that reach its end
	private final Map<Local, BitSet> defsOf = new HashMap<>();

	public SmartLocalDefs(UnitGraph graph, LiveLocals live) {
		this.graph = graph;
		units = new Unit[graph.size()];
		int n = 0;
		for (Unit u : graph) {
			index.put(u, n);
			units[n++] = u;
		}
		Local[] defined = new Local[n];
		for (int i = 0; i < n; i++) {
			defined[i] = localDef(units[i]);
			if (defined[i] != null) {
				defsOf.computeIfAbsent(defined[i], l -> new BitSet()).set(i);
			}
		}
		out = new BitSet[n];
		for (int i = 0; i < n; i++) {
			out[i] = new BitSet();
		}
		ArrayDeque<Integer> work = new ArrayDeque<>(n);
		boolean[] queued = new boolean[n];
		for (int i = 0; i < n; i++) {
			work.add(i);
			queued[i] = true;
		}
		BitSet in = new BitSet();
		while (!work.isEmpty()) {
			int i = work.poll();
			queued[i] = false;
			in.clear();
			for (Unit p : graph.getPredsOf(units[i])) {
				in.or(out[index.get(p)]);
			}
			if (defined[i] != null) {
				in.andNot(defsOf.get(defined[i]));
				in.set(i);
			}
			if (!in.equals(out[i])) {
				out[i].clear();
				out[i].or(in);
				for (Unit s : graph.getSuccsOf(units[i])) {
					int j = index.get(s);
					if (!queued[j]) {
						queued[j] = true;
						work.add(j);
					}
				}
			}
		}
		if (n <= CHECK) {
			check(new XmartLocalDefs(graph, live));
		}
	}

	private static Local localDef(Unit u) {
		List<ValueBox> boxes = u.getDefBoxes();
		if (boxes.isEmpty()) {
			return null;
		}
		if (boxes.size() != 1) {
			throw new RuntimeException("more than one definition in " + u);
		}
		Value v = boxes.get(0).getValue();
		return v instanceof Local ? (Local) v : null;
	}

	@Override
	public List<Unit> getDefsOfAt(Local local, Unit unit) {
		List<Unit> defs = new ArrayList<>();
		BitSet of = defsOf.get(local);
		if (of == null) {
			return defs;
		}
		BitSet in = new BitSet();
		for (Unit p : graph.getPredsOf(unit)) {
			in.or(out[index.get(p)]);
		}
		in.and(of);
		for (int i = in.nextSetBit(0); i >= 0; i = in.nextSetBit(i + 1)) {
			defs.add(units[i]);
		}
		return defs;
	}

	private void check(LocalDefs original) {
		for (Unit u : units) {
			for (ValueBox box : u.getUseBoxes()) {
				if (box.getValue() instanceof Local) {
					Local l = (Local) box.getValue();
					List<Unit> theirs = original.getDefsOfAt(l, u);
					if (!new HashSet<>(getDefsOfAt(l, u)).equals(new HashSet<>(theirs))) {
						throw new IllegalStateException("academy.soot.check: definitions of " + l + " at " + u + " differ in " + graph.getBody().getMethod());
					}
				}
			}
		}
	}
}
