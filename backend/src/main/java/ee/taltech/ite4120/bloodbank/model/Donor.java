package ee.taltech.ite4120.bloodbank.model;

import java.time.LocalDate;

public class Donor {
	private Long id;
	private String donorCode;
	private String displayName;
	private String bloodTypeCode;
	private LocalDate externalLastDonationDate;
	private LocalDate lastDonationDate;
	private Integer cooldownDaysRemaining;
	private String sysStatus;

	public String getSysStatus() { return sysStatus; }
	public void setSysStatus(String sysStatus) { this.sysStatus = sysStatus; }
	public Long getId() { return id; }
	public void setId(Long id) { this.id = id; }
	public String getDonorCode() { return donorCode; }
	public void setDonorCode(String donorCode) { this.donorCode = donorCode; }
	public String getDisplayName() { return displayName; }
	public void setDisplayName(String displayName) { this.displayName = displayName; }
	public String getBloodTypeCode() { return bloodTypeCode; }
	public void setBloodTypeCode(String bloodTypeCode) { this.bloodTypeCode = bloodTypeCode; }
	public LocalDate getExternalLastDonationDate() { return externalLastDonationDate; }
	public void setExternalLastDonationDate(LocalDate externalLastDonationDate) { this.externalLastDonationDate = externalLastDonationDate; }
	public LocalDate getLastDonationDate() { return lastDonationDate; }
	public void setLastDonationDate(LocalDate lastDonationDate) { this.lastDonationDate = lastDonationDate; }
	public Integer getCooldownDaysRemaining() { return cooldownDaysRemaining; }
	public void setCooldownDaysRemaining(Integer cooldownDaysRemaining) { this.cooldownDaysRemaining = cooldownDaysRemaining; }
}
