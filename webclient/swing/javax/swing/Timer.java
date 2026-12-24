package javax.swing;

import java.awt.EventQueue;
import java.awt.event.ActionEvent;
import java.awt.event.ActionListener;

public class Timer {
	private final ActionListener does;
	private int delay, first;
	private boolean repeats = true;
	/** Which start is running; none when even stopped. */
	private int run;
	private boolean on;

	public Timer(int delay, ActionListener does) {
		this.delay = first = delay;
		this.does = does;
	}

	public void setRepeats(boolean repeats) {
		this.repeats = repeats;
	}

	public void setDelay(int delay) {
		this.delay = delay;
	}

	public void setInitialDelay(int first) {
		this.first = first;
	}

	public boolean isRunning() {
		return on;
	}

	public void start() {
		if (on) {
			return;
		}
		on = true;
		int mine = ++run;
		Thread t = new Thread(() -> {
			int wait = first;
			do {
				try {
					Thread.sleep(wait);
				} catch (InterruptedException e) {
					return;
				}
				if (mine != run || !on) {
					return;
				}
				on = repeats;
				EventQueue.invokeLater(() -> {
					if (mine == run) {
						does.actionPerformed(new ActionEvent(this, ActionEvent.ACTION_PERFORMED, null));
					}
				});
				wait = delay;
			} while (repeats);
		}, "swing-timer");
		t.setDaemon(true);
		t.start();
	}

	public void stop() {
		on = false;
		run++;
	}

	public void restart() {
		stop();
		start();
	}
}
