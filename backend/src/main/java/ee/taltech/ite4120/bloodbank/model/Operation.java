package ee.taltech.ite4120.bloodbank.model;

import java.time.OffsetDateTime;

public class Operation {
	private Long id;
	private String operationCode;
	private String hospitalName;
	private OffsetDateTime scheduledAt;
	private String requestedBloodTypeCode;
	private Integer requiredUnits;
	private String status;
	private Integer allocatedUnits;

	public Long getId() { return id; }
	public void setId(Long id) { this.id = id; }
	public String getOperationCode() { return operationCode; }
	public void setOperationCode(String operationCode) { this.operationCode = operationCode; }
	public String getHospitalName() { return hospitalName; }
	public void setHospitalName(String hospitalName) { this.hospitalName = hospitalName; }
	public OffsetDateTime getScheduledAt() { return scheduledAt; }
	public void setScheduledAt(OffsetDateTime scheduledAt) { this.scheduledAt = scheduledAt; }
	public String getRequestedBloodTypeCode() { return requestedBloodTypeCode; }
	public void setRequestedBloodTypeCode(String requestedBloodTypeCode) { this.requestedBloodTypeCode = requestedBloodTypeCode; }
	public Integer getRequiredUnits() { return requiredUnits; }
	public void setRequiredUnits(Integer requiredUnits) { this.requiredUnits = requiredUnits; }
	public String getStatus() { return status; }
	public void setStatus(String status) { this.status = status; }
	public Integer getAllocatedUnits() { return allocatedUnits; }
	public void setAllocatedUnits(Integer allocatedUnits) { this.allocatedUnits = allocatedUnits; }
}
