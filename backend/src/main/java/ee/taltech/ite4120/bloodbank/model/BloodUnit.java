package ee.taltech.ite4120.bloodbank.model;

import java.time.LocalDate;

public class BloodUnit {
	private Long id;
	private String unitCode;
	private Long donationId;
	private String bloodTypeCode;
	private String status;
	private LocalDate expiresOn;

	public Long getId() { return id; }
	public void setId(Long id) { this.id = id; }
	public String getUnitCode() { return unitCode; }
	public void setUnitCode(String unitCode) { this.unitCode = unitCode; }
	public Long getDonationId() { return donationId; }
	public void setDonationId(Long donationId) { this.donationId = donationId; }
	public String getBloodTypeCode() { return bloodTypeCode; }
	public void setBloodTypeCode(String bloodTypeCode) { this.bloodTypeCode = bloodTypeCode; }
	public String getStatus() { return status; }
	public void setStatus(String status) { this.status = status; }
	public LocalDate getExpiresOn() { return expiresOn; }
	public void setExpiresOn(LocalDate expiresOn) { this.expiresOn = expiresOn; }
}
