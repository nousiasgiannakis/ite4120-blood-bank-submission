package ee.taltech.ite4120.bloodbank.model;

import java.time.LocalDate;

public class Donation {
	private Long id;
	private Long donorId;
	private LocalDate donatedOn;
	private Integer volumeMl;
	private String result;

	public Long getId() { return id; }
	public void setId(Long id) { this.id = id; }
	public Long getDonorId() { return donorId; }
	public void setDonorId(Long donorId) { this.donorId = donorId; }
	public LocalDate getDonatedOn() { return donatedOn; }
	public void setDonatedOn(LocalDate donatedOn) { this.donatedOn = donatedOn; }
	public Integer getVolumeMl() { return volumeMl; }
	public void setVolumeMl(Integer volumeMl) { this.volumeMl = volumeMl; }
	public String getResult() { return result; }
	public void setResult(String result) { this.result = result; }
}
