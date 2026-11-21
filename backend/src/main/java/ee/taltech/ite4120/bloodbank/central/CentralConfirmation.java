package ee.taltech.ite4120.bloodbank.central;

public class CentralConfirmation {
	private String confirmationCode;
	private String availabilityStatus;

	public CentralConfirmation() {}

	public CentralConfirmation(String confirmationCode, String availabilityStatus) {
		this.confirmationCode = confirmationCode;
		this.availabilityStatus = availabilityStatus;
	}

	public String getConfirmationCode() { return confirmationCode; }
	public void setConfirmationCode(String confirmationCode) { this.confirmationCode = confirmationCode; }
	public String getAvailabilityStatus() { return availabilityStatus; }
	public void setAvailabilityStatus(String availabilityStatus) { this.availabilityStatus = availabilityStatus; }
}
