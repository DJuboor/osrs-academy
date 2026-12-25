package java.awt.datatransfer;

import academy.awt.Host;

/** The platform's clipboard, as text. */
public class Clipboard {
	public static final Clipboard SYSTEM = new Clipboard();

	public Object getData(DataFlavor flavor) throws UnsupportedFlavorException, java.io.IOException {
		Host.Desk desk = Host.desk;
		String text = desk == null ? null : desk.clipboard();
		if (text == null) {
			throw new UnsupportedFlavorException(flavor);
		}
		return text;
	}

	public void setContents(Transferable contents, ClipboardOwner owner) {
		Host.Desk desk = Host.desk;
		try {
			if (desk != null) {
				desk.clipboard(String.valueOf(contents.getTransferData(DataFlavor.stringFlavor)));
			}
		} catch (UnsupportedFlavorException | java.io.IOException e) {
			// nothing to put there
		}
	}
}
