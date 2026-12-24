package javax.swing.text;

import java.awt.AWTEvent;
import java.awt.Color;
import java.awt.Dimension;
import java.awt.FontMetrics;
import java.awt.Graphics;
import java.awt.Insets;
import java.awt.Rectangle;
import java.awt.Toolkit;
import java.awt.datatransfer.DataFlavor;
import java.awt.datatransfer.StringSelection;
import java.awt.event.FocusEvent;
import java.awt.event.InputEvent;
import java.awt.event.KeyEvent;
import java.awt.event.MouseAdapter;
import java.awt.event.MouseEvent;
import java.util.ArrayList;
import java.util.List;
import javax.swing.JComponent;
import javax.swing.event.DocumentEvent;
import javax.swing.event.DocumentListener;

/** Text that is typed in: a caret, a selection, and lines that wrap when they are asked to. */
public abstract class JTextComponent extends JComponent {
	private final AbstractDocument document = new PlainDocument();
	/** The selection is between them; the caret is at the second. */
	private int from, caret;
	private boolean editable = true;
	private Color caretColor, selection = new Color(77, 77, 77), selectedText;
	/** Where the lines begin and end, for the text and width they were found for. */
	private List<int[]> lines;
	private int linesAt = -1;
	/** How far a line longer than its field is moved left. */
	private int moved;

	protected JTextComponent() {
		setOpaque(true);
		document.addDocumentListener(new DocumentListener() {
			@Override
			public void insertUpdate(DocumentEvent e) {
				if (from >= e.getOffset()) {
					from += e.getLength();
				}
				if (caret >= e.getOffset()) {
					caret += e.getLength();
				}
				changed();
			}

			@Override
			public void removeUpdate(DocumentEvent e) {
				from = after(from, e);
				caret = after(caret, e);
				changed();
			}

			@Override
			public void changedUpdate(DocumentEvent e) {
			}
		});
		// Swing's own are on every field: the client takes the last of them off its search boxes
		addMouseListener(new MouseAdapter() {
		});
	}

	private static int after(int at, DocumentEvent e) {
		return at <= e.getOffset() ? at : Math.max(e.getOffset(), at - e.getLength());
	}

	private void changed() {
		lines = null;
		if (wraps()) {
			revalidate();
		} else {
			invalidate();
			repaint();
		}
	}

	/** Whether it has more than one line, and whether a long one goes on in the next. */
	protected boolean many() {
		return false;
	}

	protected boolean wraps() {
		return false;
	}

	/** The text as it is seen. */
	protected String seen() {
		return getText();
	}

	protected int inset(int room, int wide) {
		return 0;
	}

	@Override
	protected Color lookBackground() {
		return new Color(30, 30, 30);
	}

	@Override
	protected Color lookForeground() {
		return new Color(198, 198, 198);
	}

	public Document getDocument() {
		return document;
	}

	public String getText() {
		try {
			return document.getText(0, document.getLength());
		} catch (BadLocationException e) {
			throw new IllegalStateException(e);
		}
	}

	public void setText(String s) {
		if (!getText().equals(s == null ? "" : s)) {
			put(0, document.getLength(), s);
		}
	}

	private void put(int at, int length, String s) {
		try {
			document.replace(at, length, s, null);
		} catch (BadLocationException e) {
			throw new IllegalStateException(e);
		}
	}

	public void replaceSelection(String s) {
		put(Math.min(from, caret), Math.abs(caret - from), s);
		from = caret;
	}

	public String getSelectedText() {
		return from == caret ? null : getText().substring(Math.min(from, caret), Math.max(from, caret));
	}

	public void select(int a, int b) {
		from = Math.max(0, Math.min(document.getLength(), a));
		caret = Math.max(0, Math.min(document.getLength(), b));
		show();
	}

	public void selectAll() {
		select(0, document.getLength());
	}

	public int getCaretPosition() {
		return caret;
	}

	public void setCaretPosition(int at) {
		select(at, at);
	}

	public boolean isEditable() {
		return editable;
	}

	public void setEditable(boolean editable) {
		this.editable = editable;
		repaint();
	}

	public void setCaretColor(Color c) {
		caretColor = c;
	}

	public void setSelectionColor(Color c) {
		selection = c;
	}

	public void setSelectedTextColor(Color c) {
		selectedText = c;
	}

	private FontMetrics fm() {
		return getFontMetrics(getFont());
	}

	private int room() {
		Insets in = getInsets();
		return getWidth() - in.left - in.right;
	}

	@Override
	public void setSize(int w, int h) {
		boolean other = w != getWidth();
		super.setSize(w, h);
		if (other && wraps()) {
			lines = null;
			revalidate();
		}
	}

	private List<int[]> lines() {
		int room = wraps() && getWidth() > 0 ? Math.max(1, room()) : Integer.MAX_VALUE;
		if (lines != null && linesAt == room) {
			return lines;
		}
		String s = seen();
		FontMetrics m = fm();
		lines = new ArrayList<>();
		linesAt = room;
		int start = 0;
		while (true) {
			int end = many() ? s.indexOf('\n', start) : -1;
			end = end < 0 ? s.length() : end;
			while (room != Integer.MAX_VALUE && m.stringWidth(s.substring(start, end)) > room) {
				int cut = start, x = 0, gap = -1;
				for (; cut < end; cut++) {
					x += m.charWidth(s.charAt(cut));
					if (x > room && cut > start) {
						break;
					}
					if (s.charAt(cut) == ' ') {
						gap = cut + 1;
					}
				}
				if (cut >= end) {
					break;
				}
				cut = gap > start ? gap : cut;
				lines.add(new int[] {start, cut});
				start = cut;
			}
			lines.add(new int[] {start, end});
			if (end >= s.length()) {
				return lines;
			}
			start = end + 1;
		}
	}

	private int lineOf(int at) {
		List<int[]> l = lines();
		for (int i = l.size() - 1; i > 0; i--) {
			if (at >= l.get(i)[0]) {
				return i;
			}
		}
		return 0;
	}

	@Override
	protected Dimension wantedSize() {
		Insets in = getInsets();
		int w = 0;
		FontMetrics m = fm();
		for (int[] l : lines()) {
			w = Math.max(w, m.stringWidth(seen().substring(l[0], l[1])));
		}
		return new Dimension(w + 1 + in.left + in.right, lines().size() * m.getHeight() + in.top + in.bottom);
	}

	/** The top of the first line. */
	private int top() {
		Insets in = getInsets();
		return many() ? in.top : in.top + (getHeight() - in.top - in.bottom - fm().getHeight()) / 2;
	}

	private int left(int[] line) {
		return getInsets().left - moved + (moved > 0 ? 0 : inset(room(), fm().stringWidth(seen().substring(line[0], line[1]))));
	}

	/** Keeps the caret in sight. */
	private void show() {
		repaint();
		if (getWidth() == 0) {
			return;
		}
		int i = lineOf(caret), h = fm().getHeight();
		if (many()) {
			scrollRectToVisible(new Rectangle(0, top() + i * h, 1, h));
			return;
		}
		int x = fm().stringWidth(seen().substring(0, caret)), all = fm().stringWidth(seen()), room = Math.max(1, room() - 1);
		moved = all <= room ? 0 : Math.max(x - room, Math.min(moved, Math.min(x, all - room)));
	}

	private int at(int x, int y) {
		List<int[]> l = lines();
		int[] line = l.get(Math.max(0, Math.min(l.size() - 1, (y - top()) / fm().getHeight())));
		String s = seen();
		int at = line[0], px = left(line);
		while (at < line[1]) {
			int w = fm().charWidth(s.charAt(at));
			if (x < px + w / 2) {
				break;
			}
			px += w;
			at++;
		}
		return at;
	}

	@Override
	protected boolean takesMouse() {
		return true;
	}

	@Override
	protected void own(AWTEvent e) {
		super.own(e);
		switch (e.getID()) {
			case MouseEvent.MOUSE_PRESSED: {
				MouseEvent m = (MouseEvent) e;
				requestFocusInWindow();
				if (m.getButton() != MouseEvent.BUTTON1) {
					break;
				}
				if (m.getClickCount() == 2) {
					select(word(at(m.getX(), m.getY()), -1), word(at(m.getX(), m.getY()), 1));
				} else if (m.getClickCount() > 2) {
					selectAll();
				} else {
					int at = at(m.getX(), m.getY());
					select(m.isShiftDown() ? from : at, at);
				}
				break;
			}
			case MouseEvent.MOUSE_DRAGGED:
				select(from, at(((MouseEvent) e).getX(), ((MouseEvent) e).getY()));
				break;
			case KeyEvent.KEY_PRESSED:
				if (!((KeyEvent) e).isConsumed()) {
					pressed((KeyEvent) e);
				}
				break;
			case KeyEvent.KEY_TYPED:
				typed((KeyEvent) e);
				break;
			case FocusEvent.FOCUS_LOST: case FocusEvent.FOCUS_GAINED:
				repaint();
				break;
			default:
		}
	}

	private int word(int at, int way) {
		String s = getText();
		while (way < 0 && at > 0 && Character.isWhitespace(s.charAt(at - 1)) && at < s.length() && Character.isWhitespace(s.charAt(at))) {
			at--;
		}
		while (way < 0 ? at > 0 && !Character.isWhitespace(s.charAt(at - 1)) : at < s.length() && !Character.isWhitespace(s.charAt(at))) {
			at += way;
		}
		return at;
	}

	private void typed(KeyEvent e) {
		char c = e.getKeyChar();
		if (!editable || c < 32 || c == 127 || c == KeyEvent.CHAR_UNDEFINED || !e.isAltDown() && (e.isControlDown() || e.isMetaDown())) {
			return;
		}
		replaceSelection(String.valueOf(c));
		show();
	}

	/** Enter in a text of one line. */
	protected void entered() {
	}

	private void move(int to, boolean keep) {
		to = Math.max(0, Math.min(document.getLength(), to));
		select(keep ? from : to, to);
	}

	private void pressed(KeyEvent e) {
		boolean command = (e.getModifiersEx() & (InputEvent.CTRL_DOWN_MASK | InputEvent.META_DOWN_MASK)) != 0, shift = e.isShiftDown();
		int[] line = lines().get(lineOf(caret));
		switch (e.getKeyCode()) {
			case KeyEvent.VK_LEFT:
				move(command ? word(Math.max(0, caret - 1), -1) : from != caret && !shift ? Math.min(from, caret) : caret - 1, shift);
				break;
			case KeyEvent.VK_RIGHT:
				move(command ? word(Math.min(document.getLength(), caret + 1), 1) : from != caret && !shift ? Math.max(from, caret) : caret + 1, shift);
				break;
			case KeyEvent.VK_UP: case KeyEvent.VK_DOWN:
				if (many()) {
					int x = left(line) + fm().stringWidth(seen().substring(line[0], caret));
					move(at(x + 1, top() + (lineOf(caret) + (e.getKeyCode() == KeyEvent.VK_UP ? -1 : 1)) * fm().getHeight()), shift);
				}
				break;
			case KeyEvent.VK_HOME:
				move(command ? 0 : line[0], shift);
				break;
			case KeyEvent.VK_END:
				move(command ? document.getLength() : line[1], shift);
				break;
			case KeyEvent.VK_BACK_SPACE: case KeyEvent.VK_DELETE:
				if (!editable) {
					break;
				}
				if (from == caret) {
					boolean back = e.getKeyCode() == KeyEvent.VK_BACK_SPACE;
					from = command ? word(Math.max(0, Math.min(document.getLength(), caret + (back ? -1 : 1))), back ? -1 : 1) : Math.max(0, Math.min(document.getLength(), caret + (back ? -1 : 1)));
				}
				replaceSelection("");
				show();
				break;
			case KeyEvent.VK_ENTER:
				if (!many()) {
					entered();
				} else if (editable) {
					replaceSelection("\n");
					show();
				}
				break;
			case KeyEvent.VK_A:
				if (command) {
					selectAll();
				}
				break;
			case 'C': case 'X':
				if (command && from != caret && copies()) {
					StringSelection s = new StringSelection(getSelectedText());
					Toolkit.getDefaultToolkit().getSystemClipboard().setContents(s, s);
					if (e.getKeyCode() == 'X' && editable) {
						replaceSelection("");
						show();
					}
				}
				break;
			case 'V':
				if (command && editable) {
					paste();
				}
				break;
			default:
		}
	}

	protected boolean copies() {
		return true;
	}

	public void paste() {
		String s;
		try {
			s = (String) Toolkit.getDefaultToolkit().getSystemClipboard().getData(DataFlavor.stringFlavor);
		} catch (Exception e) {
			return; // nothing there that is text
		}
		if (s != null) {
			replaceSelection(many() ? s.replace("\r", "") : s.replace("\r", "").replace('\n', ' '));
			show();
		}
	}

	@Override
	protected void paintComponent(Graphics g) {
		super.paintComponent(g);
		Insets in = getInsets();
		g.clipRect(in.left, in.top, getWidth() - in.left - in.right, getHeight() - in.top - in.bottom);
		String s = seen();
		FontMetrics m = fm();
		int y = top(), h = m.getHeight(), a = Math.min(from, caret), b = Math.max(from, caret), at = lineOf(caret), i = 0;
		boolean focused = hasFocus();
		Rectangle clip = g.getClipBounds();
		g.setFont(getFont());
		for (int[] l : lines()) {
			if (clip == null || y < clip.y + clip.height && y + h > clip.y) {
				int x = left(l);
				String text = s.substring(l[0], l[1]);
				int sa = Math.max(a, l[0]), sb = Math.min(b, l[1]);
				g.setColor(isEnabled() ? getForeground() : new Color(110, 110, 110));
				if (sb > sa && focused) {
					int x1 = x + m.stringWidth(s.substring(l[0], sa)), x2 = x + m.stringWidth(s.substring(l[0], sb));
					g.setColor(selection);
					g.fillRect(x1, y, x2 - x1, h);
					g.setColor(getForeground());
					g.drawString(s.substring(l[0], sa), x, y + m.getAscent());
					g.drawString(s.substring(sb, l[1]), x2, y + m.getAscent());
					g.setColor(selectedText == null ? getForeground() : selectedText);
					g.drawString(s.substring(sa, sb), x1, y + m.getAscent());
				} else {
					g.drawString(text, x, y + m.getAscent());
				}
				if (focused && editable && i == at) {
					g.setColor(caretColor == null ? getForeground() : caretColor);
					g.fillRect(Math.min(getWidth() - in.right - 1, x + m.stringWidth(s.substring(l[0], Math.max(l[0], Math.min(l[1], caret))))), y, 1, h);
				}
			}
			y += h;
			i++;
		}
	}
}
