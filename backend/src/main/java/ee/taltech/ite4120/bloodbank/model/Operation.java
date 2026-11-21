package ee.taltech.ite4120.bloodbank.model;

import java.time.OffsetDateTime;

public class Operation {
	private Long id;
	private String operationCode;
	private String surgeryRoomCode;
	private OffsetDateTime scheduledAt;
	private OffsetDateTime originalScheduledAt;
	private OffsetDateTime completedAt;
	private String requestedBloodTypeCode;
	private Integer requiredUnits;
	private String status;
	private Integer allocatedUnits;
	private Integer daysFromToday;
	private String scheduleAssessment;

	public Long getId() { return id; }
	public void setId(Long id) { this.id = id; }
	public String getOperationCode() { return operationCode; }
	public void setOperationCode(String operationCode) { this.operationCode = operationCode; }
	public String getSurgeryRoomCode() { return surgeryRoomCode; }
	public void setSurgeryRoomCode(String surgeryRoomCode) { this.surgeryRoomCode = surgeryRoomCode; }
	public OffsetDateTime getScheduledAt() { return scheduledAt; }
	public void setScheduledAt(OffsetDateTime scheduledAt) { this.scheduledAt = scheduledAt; }
	public OffsetDateTime getOriginalScheduledAt() { return originalScheduledAt; }
	public void setOriginalScheduledAt(OffsetDateTime originalScheduledAt) { this.originalScheduledAt = originalScheduledAt; }
	public OffsetDateTime getCompletedAt() { return completedAt; }
	public void setCompletedAt(OffsetDateTime completedAt) { this.completedAt = completedAt; }
	public String getRequestedBloodTypeCode() { return requestedBloodTypeCode; }
	public void setRequestedBloodTypeCode(String requestedBloodTypeCode) { this.requestedBloodTypeCode = requestedBloodTypeCode; }
	public Integer getRequiredUnits() { return requiredUnits; }
	public void setRequiredUnits(Integer requiredUnits) { this.requiredUnits = requiredUnits; }
	public String getStatus() { return status; }
	public void setStatus(String status) { this.status = status; }
	public Integer getAllocatedUnits() { return allocatedUnits; }
	public void setAllocatedUnits(Integer allocatedUnits) { this.allocatedUnits = allocatedUnits; }
	public Integer getDaysFromToday() { return daysFromToday; }
	public void setDaysFromToday(Integer daysFromToday) { this.daysFromToday = daysFromToday; }
	public String getScheduleAssessment() { return scheduleAssessment; }
	public void setScheduleAssessment(String scheduleAssessment) { this.scheduleAssessment = scheduleAssessment; }
}
