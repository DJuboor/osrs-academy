package java.awt.datatransfer;

public class StringSelection implements Transferable, ClipboardOwner {
	private final String data;

	public StringSelection(String data) {
		this.data = data;
	}

	@Override
	public Object getTransferData(DataFlavor flavor) {
		return data;
	}
}
