package ee.taltech.ite4120.bloodbank.model;

import java.time.OffsetDateTime;

public class UnitEvent {
	private Long id;
	private Long unitId;
	private String eventType;
	private OffsetDateTime occurredAt;
	private Long operationId;
	private String note;

	public Long getId() { return id; }
	public void setId(Long id) { this.id = id; }
	public Long getUnitId() { return unitId; }
	public void setUnitId(Long unitId) { this.unitId = unitId; }
	public String getEventType() { return eventType; }
	public void setEventType(String eventType) { this.eventType = eventType; }
	public OffsetDateTime getOccurredAt() { return occurredAt; }
	public void setOccurredAt(OffsetDateTime occurredAt) { this.occurredAt = occurredAt; }
	public Long getOperationId() { return operationId; }
	public void setOperationId(Long operationId) { this.operationId = operationId; }
	public String getNote() { return note; }
	public void setNote(String note) { this.note = note; }
}
