package ee.taltech.ite4120.bloodbank.repository;

import ee.taltech.ite4120.bloodbank.model.BloodUnit;
import ee.taltech.ite4120.bloodbank.model.Donation;
import ee.taltech.ite4120.bloodbank.model.Donor;
import ee.taltech.ite4120.bloodbank.model.Operation;
import ee.taltech.ite4120.bloodbank.model.SurgeryRoom;
import ee.taltech.ite4120.bloodbank.model.UnitEvent;
import java.time.LocalDate;
import java.time.OffsetDateTime;
import java.util.List;
import org.helex.commons.db.bean.PgBeanProcessor;
import org.helex.commons.db.repo.BaseRepository;
import org.springframework.stereotype.Repository;

@Repository
public class BloodBankRepository extends BaseRepository {
	private final PgBeanProcessor donorBp = new PgBeanProcessor(Donor.class);
	private final PgBeanProcessor donationBp = new PgBeanProcessor(Donation.class);
	private final PgBeanProcessor unitBp = new PgBeanProcessor(BloodUnit.class);
	private final PgBeanProcessor operationBp = new PgBeanProcessor(Operation.class);
	private final PgBeanProcessor surgeryRoomBp = new PgBeanProcessor(SurgeryRoom.class);
	private final PgBeanProcessor eventBp = new PgBeanProcessor(UnitEvent.class);

	public Donor insertDonor(Donor donor) {
		Long id = queryForObject("insert into bloodbank.donor (donor_code, display_name, blood_type_code) values (?, ?, ?) returning id",
				Long.class, donor.getDonorCode(), donor.getDisplayName(), donor.getBloodTypeCode());
		donor.setId(id);
		return donor;
	}

	public Donor loadDonor(Long id) {
		return getBean("select d.*, greatest(d.external_last_donation_date, (select max(dn.donated_on) "
				+ "from bloodbank.donation dn where dn.donor_id = d.id and dn.sys_status = 'A' "
				+ "and not exists (select 1 from bloodbank.donation_event de where de.donation_id = dn.id "
				+ "and de.event_type = 'VOIDED' and de.sys_status = 'A'))) as last_donation_date "
				+ "from bloodbank.donor d where d.id = ? and d.sys_status = 'A'", donorBp, id);
	}

	public List<Donor> donors() {
		return getBeans("select d.*, greatest(d.external_last_donation_date, (select max(dn.donated_on) "
				+ "from bloodbank.donation dn where dn.donor_id = d.id and dn.sys_status = 'A' "
				+ "and not exists (select 1 from bloodbank.donation_event de where de.donation_id = dn.id "
				+ "and de.event_type = 'VOIDED' and de.sys_status = 'A'))) as last_donation_date "
				+ "from bloodbank.donor d where d.sys_status = 'A' order by d.donor_code", donorBp);
	}

	public int countDonors(String text, boolean includeRetired) {
		return queryForObject("select count(*) from bloodbank.donor d where "
				+ (includeRetired ? "d.sys_status in ('A', 'C')" : "d.sys_status = 'A'")
				+ " and (lower(d.donor_code) like ? or lower(d.display_name) like ?)",
				Integer.class, text, text);
	}

	public List<Donor> donorPage(String text, boolean includeRetired, String order, int limit, int offset) {
		return getBeans("select d.*, greatest(d.external_last_donation_date, (select max(dn.donated_on) "
				+ "from bloodbank.donation dn where dn.donor_id = d.id and dn.sys_status = 'A' "
				+ "and not exists (select 1 from bloodbank.donation_event de where de.donation_id = dn.id "
				+ "and de.event_type = 'VOIDED' and de.sys_status = 'A'))) as last_donation_date "
				+ "from bloodbank.donor d where " + (includeRetired ? "d.sys_status in ('A', 'C')" : "d.sys_status = 'A'")
				+ " and (lower(d.donor_code) like ? or lower(d.display_name) like ?) order by " + order
				+ ", d.id asc limit ? offset ?", donorBp, text, text, limit, offset);
	}

	public Donor loadDonorIncludingRetired(Long id) {
		return getBean("select d.*, greatest(d.external_last_donation_date, (select max(dn.donated_on) "
				+ "from bloodbank.donation dn where dn.donor_id = d.id and dn.sys_status = 'A' "
				+ "and not exists (select 1 from bloodbank.donation_event de where de.donation_id = dn.id "
				+ "and de.event_type = 'VOIDED' and de.sys_status = 'A'))) as last_donation_date "
				+ "from bloodbank.donor d where d.id = ? and d.sys_status in ('A', 'C')", donorBp, id);
	}

	public void lockDonor(Long id) {
		jdbcTemplate.queryForList("select id from bloodbank.donor where id = ? and sys_status in ('A', 'C') for update", Long.class, id);
	}

	public void lockDonorCode(String code) {
		jdbcTemplate.queryForList("select pg_advisory_xact_lock(hashtextextended(?, 0))", code);
	}

	public List<Donor> donorsByCode(String code) {
		return getBeans("select * from bloodbank.donor where donor_code = ? and sys_status in ('A', 'C') order by id", donorBp, code);
	}

	public boolean setDonorStatus(Long id, String from, String to) {
		return jdbcTemplate.update("update bloodbank.donor set sys_status = ? where id = ? and sys_status = ?", to, id, from) == 1;
	}

	public boolean updateDonor(Long id, String displayName, LocalDate externalLastDonationDate) {
		return jdbcTemplate.update("update bloodbank.donor set display_name = ?, external_last_donation_date = ? "
				+ "where id = ? and sys_status = 'A'", displayName, externalLastDonationDate, id) == 1;
	}

	public Donor loadDonorByCode(String code) {
		return getBean("select * from bloodbank.donor where donor_code = ? and sys_status = 'A'", donorBp, code);
	}

	public boolean bloodTypeExists(String code) {
		Integer count = queryForObject("select count(1) from bloodbank.blood_type where code = ?", Integer.class, code);
		return count != null && count > 0;
	}

	public Donation insertDonation(Donation donation) {
		Long id = queryForObject("insert into bloodbank.donation (donor_id, donated_on, volume_ml, result) values (?, ?, ?, ?) returning id",
				Long.class, donation.getDonorId(), donation.getDonatedOn(), donation.getVolumeMl(), donation.getResult());
		donation.setId(id);
		return donation;
	}

	public Donation loadDonation(Long id) {
		return getBean("select d.* from bloodbank.donation d where d.id = ? and d.sys_status = 'A' "
				+ "and not exists (select 1 from bloodbank.donation_event de where de.donation_id = d.id "
				+ "and de.event_type = 'VOIDED' and de.sys_status = 'A')", donationBp, id);
	}

	public Donation loadDonationIncludingVoided(Long id) {
		return getBean("select * from bloodbank.donation where id = ? and sys_status = 'A'", donationBp, id);
	}

	public void lockDonation(Long id) {
		jdbcTemplate.queryForObject("select id from bloodbank.donation where id = ? and sys_status = 'A' for update", Long.class, id);
	}

	public boolean isDonationVoided(Long id) {
		Integer count = queryForObject("select count(1) from bloodbank.donation_event where donation_id = ? "
				+ "and event_type = 'VOIDED' and sys_status = 'A'", Integer.class, id);
		return count != null && count > 0;
	}

	public List<Donation> donations() {
		return getBeans("select d.* from bloodbank.donation d where d.sys_status = 'A' "
				+ "and not exists (select 1 from bloodbank.donation_event de where de.donation_id = d.id "
				+ "and de.event_type = 'VOIDED' and de.sys_status = 'A') order by d.donated_on desc, d.id desc", donationBp);
	}

	public List<Donation> recentDonations(Long donorId, LocalDate since) {
		return getBeans("select d.* from bloodbank.donation d where d.donor_id = ? and d.donated_on >= ? and d.sys_status = 'A' "
				+ "and not exists (select 1 from bloodbank.donation_event de where de.donation_id = d.id "
				+ "and de.event_type = 'VOIDED' and de.sys_status = 'A') order by d.donated_on desc, d.id desc",
				donationBp, donorId, since);
	}

	public LocalDate latestDonationDate(Long donorId) {
		return queryForObject("select greatest(d.external_last_donation_date, (select max(dn.donated_on) "
				+ "from bloodbank.donation dn where dn.donor_id = d.id and dn.sys_status = 'A' "
				+ "and not exists (select 1 from bloodbank.donation_event de where de.donation_id = dn.id "
				+ "and de.event_type = 'VOIDED' and de.sys_status = 'A'))) from bloodbank.donor d where d.id = ?",
				LocalDate.class, donorId);
	}

	public boolean updateDonation(Donation donation) {
		return jdbcTemplate.update("update bloodbank.donation set donated_on = ?, volume_ml = ?, result = ? where id = ? and sys_status = 'A'",
				donation.getDonatedOn(), donation.getVolumeMl(), donation.getResult(), donation.getId()) == 1;
	}

	public void insertDonationVoidEvent(Long donationId) {
		jdbcTemplate.update("insert into bloodbank.donation_event (donation_id, event_type, occurred_at, note) "
				+ "values (?, 'VOIDED', ?, 'Donation voided by staff')", donationId, OffsetDateTime.now());
	}

	public BloodUnit insertUnit(Donation donation, String bloodTypeCode, String status, int shelfLifeDays) {
		BloodUnit unit = new BloodUnit();
		unit.setDonationId(donation.getId());
		unit.setBloodTypeCode(bloodTypeCode);
		unit.setStatus(status);
		unit.setExpiresOn(donation.getDonatedOn().plusDays(shelfLifeDays));
		Long id = queryForObject("insert into bloodbank.blood_unit (unit_code, donation_id, blood_type_code, status, expires_on) values (?, ?, ?, ?, ?) returning id",
				Long.class, "BU-" + donation.getId(), unit.getDonationId(), unit.getBloodTypeCode(), unit.getStatus(), unit.getExpiresOn());
		unit.setId(id);
		unit.setUnitCode("BU-" + donation.getId());
		return unit;
	}

	public void updateUnitExpiry(Long id, LocalDate expiresOn) {
		jdbcTemplate.update("update bloodbank.blood_unit set expires_on = ? where id = ? and sys_status = 'A'", expiresOn, id);
	}

	public void lockUnit(Long id) {
		jdbcTemplate.queryForList("select id from bloodbank.blood_unit where id = ? and sys_status = 'A' for update", Long.class, id);
	}

	public boolean unitHasEvent(Long unitId, String eventType) {
		Integer count = queryForObject("select count(1) from bloodbank.unit_event where unit_id = ? and event_type = ? and sys_status = 'A'",
				Integer.class, unitId, eventType);
		return count != null && count > 0;
	}

	public boolean unitBelongsToVoidedDonation(Long unitId) {
		Integer count = queryForObject("select count(1) from bloodbank.blood_unit u join bloodbank.donation_event de "
				+ "on de.donation_id = u.donation_id and de.event_type = 'VOIDED' and de.sys_status = 'A' "
				+ "where u.id = ?", Integer.class, unitId);
		return count != null && count > 0;
	}

	public boolean reserveAvailableUnit(Long id) {
		return jdbcTemplate.update("update bloodbank.blood_unit set status = 'RESERVED' "
				+ "where id = ? and status = 'AVAILABLE' and sys_status = 'A'", id) == 1;
	}

	public void cancelActiveAllocation(Long unitId) {
		jdbcTemplate.update("update bloodbank.unit_allocation set state = 'CANCELLED' where unit_id = ? and state = 'ACTIVE'", unitId);
	}

	public List<Long> activeAllocationUnitIds(Long operationId) {
		return jdbcTemplate.queryForList("select unit_id from bloodbank.unit_allocation where operation_id = ? and state = 'ACTIVE' order by unit_id",
				Long.class, operationId);
	}

	public void updateOperationStatus(Long id, String status, OffsetDateTime completedAt) {
		jdbcTemplate.update("update bloodbank.operation set status = ?, completed_at = ? where id = ? and sys_status = 'A'",
				status, completedAt, id);
	}

	public void lockOperation(Long id) {
		jdbcTemplate.queryForList("select id from bloodbank.operation where id = ? and sys_status = 'A' for update", Long.class, id);
	}

	public void updateOperation(Long id, OffsetDateTime scheduledAt, String surgeryRoomCode, Integer requiredUnits) {
		jdbcTemplate.update("update bloodbank.operation set scheduled_at = ?, surgery_room_code = ?, required_units = ? where id = ? and sys_status = 'A'",
				scheduledAt, surgeryRoomCode, requiredUnits, id);
	}

	public List<Long> lockActiveAllocationUnitIds(Long operationId) {
		return jdbcTemplate.queryForList("select u.id from bloodbank.blood_unit u "
				+ "join bloodbank.unit_allocation a on a.unit_id = u.id and a.state = 'ACTIVE' "
				+ "where a.operation_id = ? and u.sys_status = 'A' order by u.id for update of u", Long.class, operationId);
	}

	public LocalDate activeAllocationOperationDate(Long unitId) {
		return queryForObject("select (o.scheduled_at at time zone 'UTC')::date from bloodbank.unit_allocation a "
				+ "join bloodbank.operation o on o.id = a.operation_id where a.unit_id = ? and a.state = 'ACTIVE'",
				LocalDate.class, unitId);
	}

	public boolean surgeryRoomExists(String code) {
		Integer count = queryForObject("select count(1) from bloodbank.surgery_room where code = ?", Integer.class, code);
		return count != null && count > 0;
	}

	public List<SurgeryRoom> surgeryRooms() {
		return getBeans("select * from bloodbank.surgery_room order by code", surgeryRoomBp);
	}

	public List<Long> unitsToExpire(LocalDate date) {
		return jdbcTemplate.queryForList("select u.id from bloodbank.blood_unit u where u.expires_on <= ? "
				+ "and u.status in ('AVAILABLE', 'RESERVED', 'QUARANTINED', 'TO_BE_DISCARDED') and u.sys_status = 'A' "
				+ "and not exists (select 1 from bloodbank.unit_event e where e.unit_id = u.id and e.event_type = 'EXPIRED') order by u.id",
				Long.class, date);
	}

	public BloodUnit loadUnit(Long id) {
		return getBean("select * from bloodbank.blood_unit where id = ? and sys_status = 'A'", unitBp, id);
	}

	public BloodUnit loadUnitByDonation(Long donationId) {
		return getBean("select * from bloodbank.blood_unit where donation_id = ? and sys_status = 'A' order by id limit 1", unitBp, donationId);
	}

	public List<BloodUnit> searchUnits(String bloodTypeCode, String status) {
		StringBuilder sql = new StringBuilder("select u.* from bloodbank.blood_unit u where u.sys_status = 'A' "
				+ "and not exists (select 1 from bloodbank.donation_event de where de.donation_id = u.donation_id "
				+ "and de.event_type = 'VOIDED' and de.sys_status = 'A')");
		java.util.List<Object> args = new java.util.ArrayList<>();
		if (bloodTypeCode != null) {
			sql.append(" and u.blood_type_code = ?");
			args.add(bloodTypeCode);
		}
		if (status != null) {
			sql.append(" and u.status = ?");
			args.add(status);
		}
		sql.append(" order by u.id");
		return getBeans(sql.toString(), unitBp, args.toArray());
	}

	public void setUnitStatus(Long id, String status) {
		jdbcTemplate.update("update bloodbank.blood_unit set status = ? where id = ? and sys_status = 'A'", status, id);
	}

	public Operation insertOperation(Operation operation) {
		operation.setStatus("PLANNED");
		operation.setOriginalScheduledAt(operation.getScheduledAt());
		Long id = queryForObject("insert into bloodbank.operation (operation_code, surgery_room_code, scheduled_at, original_scheduled_at, requested_blood_type_code, required_units, status) values (?, ?, ?, ?, ?, ?, ?) returning id",
				Long.class, operation.getOperationCode(), operation.getSurgeryRoomCode(), operation.getScheduledAt(),
				operation.getOriginalScheduledAt(), operation.getRequestedBloodTypeCode(), operation.getRequiredUnits(), operation.getStatus());
		operation.setId(id);
		return operation;
	}

	public Operation loadOperation(Long id) {
		return getBean("select * from bloodbank.operation where id = ? and sys_status = 'A'", operationBp, id);
	}

	public List<Operation> operations() {
		return getBeans("select o.*, (select count(1) from bloodbank.unit_allocation a where a.operation_id = o.id and a.state = 'ACTIVE') as allocated_units "
				+ "from bloodbank.operation o where o.sys_status = 'A' order by o.scheduled_at desc, o.operation_code", operationBp);
	}

	public Operation loadOperationByCode(String code) {
		return getBean("select * from bloodbank.operation where operation_code = ? and sys_status = 'A'", operationBp, code);
	}

	public boolean activeAllocationExists(Long unitId) {
		Integer count = queryForObject("select count(1) from bloodbank.unit_allocation where unit_id = ? and state = 'ACTIVE'", Integer.class, unitId);
		return count != null && count > 0;
	}

	public void insertAllocation(Long operationId, Long unitId) {
		jdbcTemplate.update("insert into bloodbank.unit_allocation (unit_id, operation_id, allocated_at, state) values (?, ?, ?, 'ACTIVE')",
				unitId, operationId, OffsetDateTime.now());
	}

	public boolean allocationForOperationExists(Long unitId, Long operationId) {
		Integer count = queryForObject("select count(1) from bloodbank.unit_allocation where unit_id = ? and operation_id = ? and state = 'ACTIVE'",
				Integer.class, unitId, operationId);
		return count != null && count > 0;
	}

	public void markAllocationUsed(Long unitId, Long operationId) {
		jdbcTemplate.update("update bloodbank.unit_allocation set state = 'USED' where unit_id = ? and operation_id = ? and state = 'ACTIVE'",
				unitId, operationId);
	}

	public void insertEvent(Long unitId, String eventType, Long operationId, String note) {
		jdbcTemplate.update("insert into bloodbank.unit_event (unit_id, event_type, occurred_at, operation_id, note) values (?, ?, ?, ?, ?)",
				unitId, eventType, OffsetDateTime.now(), operationId, note);
	}

	public List<UnitEvent> events(Long unitId) {
		return getBeans("select * from bloodbank.unit_event where unit_id = ? and sys_status = 'A' order by occurred_at, id", eventBp, unitId);
	}
}
