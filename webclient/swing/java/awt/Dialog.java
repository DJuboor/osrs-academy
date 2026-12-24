package java.awt;

public class Dialog extends Window {
	public enum ModalityType { MODELESS, DOCUMENT_MODAL, APPLICATION_MODAL, TOOLKIT_MODAL }

	private String title;
	private ModalityType modality;

	public Dialog(Window owner, String title, ModalityType modality) {
		super(owner);
		this.title = title;
		this.modality = modality;
	}

	public String getTitle() {
		return title;
	}

	public void setTitle(String title) {
		this.title = title;
	}

	public boolean isModal() {
		return modality != null && modality != ModalityType.MODELESS;
	}

	public void setModal(boolean modal) {
		modality = modal ? ModalityType.APPLICATION_MODAL : ModalityType.MODELESS;
	}

	public void setModalityType(ModalityType modality) {
		this.modality = modality;
	}

	public void setResizable(boolean resizable) {
	}

	public void setUndecorated(boolean undecorated) {
	}
}
